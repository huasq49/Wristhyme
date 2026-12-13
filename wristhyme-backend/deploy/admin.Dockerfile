# SPDX-License-Identifier: AGPL-3.0-or-later
FROM python:3.12-alpine
WORKDIR /admin
COPY admin/ /admin/
COPY scripts/bootstrap.py scripts/healthcheck.py scripts/backup.py /admin/
ENV PYTHONDONTWRITEBYTECODE=1
USER 1000:1000
CMD ["python", "-B", "/admin/admin_server.py"]
