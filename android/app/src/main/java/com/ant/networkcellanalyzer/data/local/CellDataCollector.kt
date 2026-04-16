package com.ant.networkcellanalyzer.data.local

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.content.Context
import android.os.Build
import android.telephony.*
import androidx.core.content.ContextCompat
import com.ant.networkcellanalyzer.domain.model.CellMeasurement
import java.time.Instant

/**
 * Collects live cellular network data from Android Telephony APIs.
 *
 * Requires:
 *   - READ_PHONE_STATE permission
 *   - ACCESS_FINE_LOCATION permission (needed for getCellInfo on API 29+)
 */
class CellDataCollector(private val context: Context) {

    private val telephonyManager: TelephonyManager by lazy {
        context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    }

    /**
     * Reads current cell information and returns a [CellMeasurement].
     * Returns null if no cell info is available or permissions are missing.
     */
    @SuppressLint("MissingPermission")
    fun collect(): CellMeasurement? {
        if (!hasRequiredPermissions()) return null

        val operatorName = runCatching { telephonyManager.networkOperatorName }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }

        val mccMnc = runCatching { telephonyManager.networkOperator }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }

        val networkType = runCatching { resolveNetworkType(telephonyManager.dataNetworkType) }
            .getOrDefault("Unknown")

        val cellInfoList: List<CellInfo>? = runCatching {
            telephonyManager.allCellInfo
        }.getOrNull()

        if (cellInfoList.isNullOrEmpty()) {
            // Still report operator / network-type even if cell-level detail is missing
            return CellMeasurement(
                operatorName = operatorName,
                mccMnc = mccMnc,
                networkType = networkType,
                signalPowerDbm = null,
                snrDb = null,
                frequencyBand = null,
                cellId = null,
                measuredAt = Instant.now(),
            )
        }

        // Prefer the registered / serving cell; fall back to the first available
        val cell = cellInfoList.firstOrNull { it.isRegistered } ?: cellInfoList.first()
        return extractMeasurement(cell, operatorName, mccMnc, networkType)
    }

    // ── Extraction helpers ────────────────────────────────────────────────────

    private fun extractMeasurement(
        cell: CellInfo,
        operatorName: String?,
        mccMnc: String?,
        networkType: String?,
    ): CellMeasurement {
        return when {
            cell is CellInfoLte -> CellMeasurement(
                operatorName = operatorName,
                mccMnc = mccMnc,
                networkType = "4G",
                signalPowerDbm = cell.cellSignalStrength.dbm.toDouble().takeIf { it != Int.MAX_VALUE.toDouble() },
                snrDb = cell.cellSignalStrength.rssnr.toDouble().takeIf { it != Int.MAX_VALUE.toDouble() },
                frequencyBand = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    "Band ${cell.cellIdentity.bands.firstOrNull() ?: "?"}" else null,
                cellId = cell.cellIdentity.ci.takeIf { it != Int.MAX_VALUE }?.toString(),
                measuredAt = Instant.now(),
            )
            cell is CellInfoWcdma -> CellMeasurement(
                operatorName = operatorName,
                mccMnc = mccMnc,
                networkType = "3G",
                signalPowerDbm = cell.cellSignalStrength.dbm.toDouble().takeIf { it != Int.MAX_VALUE.toDouble() },
                snrDb = null,
                frequencyBand = null,
                cellId = cell.cellIdentity.cid.takeIf { it != Int.MAX_VALUE }?.toString(),
                measuredAt = Instant.now(),
            )
            cell is CellInfoGsm -> CellMeasurement(
                operatorName = operatorName,
                mccMnc = mccMnc,
                networkType = "2G",
                signalPowerDbm = cell.cellSignalStrength.dbm.toDouble().takeIf { it != Int.MAX_VALUE.toDouble() },
                snrDb = null,
                frequencyBand = null,
                cellId = cell.cellIdentity.cid.takeIf { it != Int.MAX_VALUE }?.toString(),
                measuredAt = Instant.now(),
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cell is CellInfoNr ->
                extractNrMeasurement(cell, operatorName, mccMnc)
            else -> CellMeasurement(
                operatorName = operatorName,
                mccMnc = mccMnc,
                networkType = networkType,
                signalPowerDbm = null,
                snrDb = null,
                frequencyBand = null,
                cellId = null,
                measuredAt = Instant.now(),
            )
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun extractNrMeasurement(
        cell: CellInfoNr,
        operatorName: String?,
        mccMnc: String?,
    ): CellMeasurement {
        val nrIdentity = cell.cellIdentity as? CellIdentityNr
        val nrSignal = cell.cellSignalStrength as? CellSignalStrengthNr
        return CellMeasurement(
            operatorName = operatorName,
            mccMnc = mccMnc,
            networkType = "5G",
            signalPowerDbm = nrSignal?.dbm?.toDouble()?.takeIf { it != Int.MAX_VALUE.toDouble() },
            snrDb = nrSignal?.ssSinr?.toDouble()?.takeIf { it != Int.MAX_VALUE.toDouble() },
            frequencyBand = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                "Band ${nrIdentity?.bands?.firstOrNull() ?: "?"}" else null,
            cellId = nrIdentity?.nci?.takeIf { it != Long.MAX_VALUE }?.toString(),
            measuredAt = Instant.now(),
        )
    }

    /** Maps Android TelephonyManager network-type constant to a human-readable label. */
    private fun resolveNetworkType(type: Int): String = when (type) {
        TelephonyManager.NETWORK_TYPE_GPRS,
        TelephonyManager.NETWORK_TYPE_EDGE,
        TelephonyManager.NETWORK_TYPE_CDMA,
        TelephonyManager.NETWORK_TYPE_1xRTT,
        TelephonyManager.NETWORK_TYPE_IDEN -> "2G"

        TelephonyManager.NETWORK_TYPE_UMTS,
        TelephonyManager.NETWORK_TYPE_EVDO_0,
        TelephonyManager.NETWORK_TYPE_EVDO_A,
        TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_HSUPA,
        TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_EVDO_B,
        TelephonyManager.NETWORK_TYPE_EHRPD,
        TelephonyManager.NETWORK_TYPE_HSPAP -> "3G"

        TelephonyManager.NETWORK_TYPE_LTE -> "4G"
        TelephonyManager.NETWORK_TYPE_NR -> "5G"

        else -> "Unknown"
    }

    private fun hasRequiredPermissions(): Boolean {
        val hasLocation = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

        val hasPhoneState = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED

        return hasLocation && hasPhoneState
    }
}
