FROM python:3.12-slim
WORKDIR /app
COPY pantrymon_server.py .
ENV PANTRYMON_PORT=8765 PANTRYMON_DB=/data/pantrymon.db
VOLUME /data
EXPOSE 8765
CMD ["python", "-u", "pantrymon_server.py"]
