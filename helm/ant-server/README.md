# ant-server Helm Chart

Deploys the ANT FastAPI server using the Docker Hub image built by CI.

## Quick start

```bash
helm upgrade --install ant-server ./helm/ant-server \
  --namespace ant --create-namespace \
  --set image.repository=<your-dockerhub-username>/ant-server \
  --set image.tag=latest \
  --set database.url="postgresql://user:pass@postgres-host:5432/ant_db"
```

## Recommended (use existing secret)

Create a secret containing `DATABASE_URL`:

```bash
kubectl create secret generic ant-server-db \
  --from-literal=DATABASE_URL='postgresql://user:pass@postgres-host:5432/ant_db' \
  -n ant
```

Then install:

```bash
helm upgrade --install ant-server ./helm/ant-server \
  --namespace ant --create-namespace \
  --set image.repository=<your-dockerhub-username>/ant-server \
  --set image.tag=latest \
  --set database.existingSecret=ant-server-db
```
