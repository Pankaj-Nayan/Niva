FROM python:3.15-slim
RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/*
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
WORKDIR /srv
COPY requirements.txt .
# Nothing is installed at runtime, so the package tools are removed. Loading LiveKit's native library
# here fails the build, not the first call, if it doesn't work on this image.
RUN pip install --no-cache-dir --require-hashes -r requirements.txt \
    && python -c "import livekit.rtc" \
    && pip uninstall -y --root-user-action=ignore setuptools wheel pip \
    && useradd --system --uid 10001 --no-create-home niva
COPY app app
USER niva
EXPOSE 8100
HEALTHCHECK --interval=15s --timeout=3s --start-period=10s \
    CMD ["python", "-c", "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8100/health', timeout=2)"]
CMD ["uvicorn", "--factory", "app.main:create_app", "--host", "0.0.0.0", "--port", "8100", "--no-access-log", "--timeout-graceful-shutdown", "30"]
