FROM python:3.12-alpine
RUN apk add --no-cache --virtual .build gcc musl-dev && pip install --no-cache-dir quickjs==1.19.4 && apk del .build
WORKDIR /runtime
USER 65534:65534
CMD ["python","/runtime/runtime.py"]
