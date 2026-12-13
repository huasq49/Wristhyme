# SPDX-License-Identifier: AGPL-3.0-or-later
# quickjs Python binding: Petter Strandmark, MIT; embedded QuickJS: Bellard/Gordon, MIT.
FROM python:3.12-alpine
RUN apk add --no-cache --virtual .build gcc musl-dev \
    && pip install --no-cache-dir quickjs==1.19.4 \
    && apk del .build
WORKDIR /runtime
COPY lx-runtime/ /runtime/
ENV PYTHONDONTWRITEBYTECODE=1
USER 1000:1000
CMD ["python", "-B", "/runtime/runtime.py"]
