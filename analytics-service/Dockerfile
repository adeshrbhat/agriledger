FROM python:3.13-slim
WORKDIR /app
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
COPY requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt && useradd --system --no-create-home agri
COPY app app
COPY services services
USER agri
EXPOSE 5000
CMD ["gunicorn","--bind","0.0.0.0:5000","--workers","2","app:create_app()"]
