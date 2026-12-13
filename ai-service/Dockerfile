FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1

WORKDIR /app

# VnCoreNLP (tách từ, giống lúc huấn luyện) chạy trên JVM qua py_vncorenlp/pyjnius.
RUN apt-get update \
    && apt-get install -y --no-install-recommends default-jre-headless \
    && rm -rf /var/lib/apt/lists/*
ENV JAVA_HOME=/usr/lib/jvm/default-java

# Cài torch bản CPU trước: bản mặc định trên Linux kèm CUDA, làm image nặng thêm nhiều GB.
COPY requirements.txt .
RUN pip install torch --index-url https://download.pytorch.org/whl/cpu \
    && pip install -r requirements.txt

# Tải jar + model tách từ vào /app/vncorenlp (không cần wget)
COPY scripts ./scripts
RUN python scripts/setup_vncorenlp.py

COPY app ./app

# Thiếu VnCoreNLP thì dừng hẳn thay vì lặng lẽ dùng pyvi (kết quả sẽ lệch so với lúc train).
ENV AI_SEGMENTER=vncorenlp

# Model không nằm trong image: mount thư mục ai-service/models vào /app/models khi chạy
# (giải nén từ ai_service_models.zip do notebook Colab xuất ra).
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
