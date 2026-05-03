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
            cell is CellInfoLte -> {
                val signal = cell.cellSignalStrength
                CellMeasurement(
                    operatorName = operatorName,
                    mccMnc = mccMnc,
                    networkType = "4G",
                    signalPowerDbm = signal.dbm.toValidDbm(),
                    // rssnr is in dB on most devices; some OEMs return it in 0.1 dB.
                    // Values outside ±50 dB are almost certainly the latter, so scale them.
                    snrDb = signal.rssnr.toValidSnr(),
                    frequencyBand = lteBandLabel(cell),
                    cellId = cell.cellIdentity.ci.takeIf { it.isValidIntSentinel() }?.toString(),
                    measuredAt = Instant.now(),
                )
            }
            cell is CellInfoWcdma -> CellMeasurement(
                operatorName = operatorName,
                mccMnc = mccMnc,
                networkType = "3G",
                signalPowerDbm = cell.cellSignalStrength.dbm.toValidDbm(),
                snrDb = null,
                frequencyBand = null,
                cellId = cell.cellIdentity.cid.takeIf { it.isValidIntSentinel() }?.toString(),
                measuredAt = Instant.now(),
            )
            cell is CellInfoGsm -> CellMeasurement(
                operatorName = operatorName,
                mccMnc = mccMnc,
                networkType = "2G",
                signalPowerDbm = cell.cellSignalStrength.dbm.toValidDbm(),
                snrDb = null,
                frequencyBand = null,
                cellId = cell.cellIdentity.cid.takeIf { it.isValidIntSentinel() }?.toString(),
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
            signalPowerDbm = nrSignal?.dbm?.toValidDbm(),
            snrDb = nrSignal?.ssSinr?.toValidSnr(),
            frequencyBand = nrBandLabel(nrIdentity),
            cellId = nrIdentity?.nci?.takeIf { it != Long.MAX_VALUE && it != CELL_INFO_UNAVAILABLE_LONG }?.toString(),
            measuredAt = Instant.now(),
        )
    }

    /**
     * Returns a human-readable LTE band label, or null if the device doesn't
     * report band information.
     *
     * On API 30+ `CellIdentityLte.bands` returns an IntArray of 3GPP band
     * numbers; an empty array means the band is unknown and we should return
     * null rather than "Band ?".
     */
    private fun lteBandLabel(cell: CellInfoLte): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val bands = cell.cellIdentity.bands
        val first = bands.firstOrNull() ?: return null
        return "Band $first"
    }

    private fun nrBandLabel(identity: CellIdentityNr?): String? {
        if (identity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val bands = identity.bands
        val first = bands.firstOrNull() ?: return null
        return "Band n$first" // NR bands are conventionally prefixed with "n"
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

    companion object {
        // android.telephony.CellInfo.UNAVAILABLE = Integer.MAX_VALUE
        // android.telephony.CellInfo.UNAVAILABLE_LONG = Long.MAX_VALUE
        // Some legacy devices use Integer.MIN_VALUE instead — guard against both.
        private const val CELL_INFO_UNAVAILABLE_LONG = Long.MAX_VALUE
    }
}

// ── Sentinel-aware conversion helpers ────────────────────────────────────────

/**
 * Converts a raw dBm reading to Double, returning null if the value is one
 * of the documented "unavailable" sentinels used by the Android Telephony API
 * (Integer.MAX_VALUE on most APIs, Integer.MIN_VALUE on some legacy devices,
 * and 0 which is also commonly returned when the radio has no reading).
 *
 * Valid dBm readings for cellular signal are in the range roughly [-150, -30].
 */
private fun Int.toValidDbm(): Double? {
    if (this == Int.MAX_VALUE || this == Int.MIN_VALUE) return null
    // Plausibility filter: real signal power is always negative and within a
    // reasonable cellular range. 0 in particular is a common "no reading" value.
    if (this >= 0 || this < -200) return null
    return this.toDouble()
}

/**
 * Converts a raw RSSNR/SINR reading to Double dB, returning null for the
 * "unavailable" sentinel.
 *
 * `CellSignalStrengthLte.getRssnr()` is documented to return dB, but several
 * OEMs (Samsung, Huawei) instead return tenths of a dB. We detect this by
 * range: real SNR/SINR is always within roughly [-30, +50] dB, so any value
 * with magnitude > 50 is assumed to be in 0.1 dB units and is scaled.
 */
private fun Int.toValidSnr(): Double? {
    if (this == Int.MAX_VALUE || this == Int.MIN_VALUE) return null
    val abs = kotlin.math.abs(this)
    // Some OEMs report rssnr in 0.1 dB units. Scale it.
    val asDouble = if (abs in 51..500) this / 10.0 else this.toDouble()
    // Final plausibility check: drop anything still way out of range.
    if (asDouble < -50 || asDouble > 60) return null
    return asDouble
}

private fun Int.isValidIntSentinel(): Boolean =
    this != Int.MAX_VALUE && this != Int.MIN_VALUE
