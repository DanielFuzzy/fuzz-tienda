# Cuts cymbals out of photos. See docs/adr/0017-cut-out-service.md
FROM python:3.13-slim
# Exists before the next step, which would otherwise create it with the mode of the file: closed.
WORKDIR /model
# BiRefNet with a small backbone, MIT licence, converted by the rembg project. Pinned by its checksum.
ADD --checksum=sha256:5600024376f572a557870a5eb0afb1e5961636bef4e1e22132025467d0f03333 --chmod=644 \
    https://github.com/danielgatis/rembg/releases/download/v0.0.0/BiRefNet-general-bb_swin_v1_tiny-epoch_232.onnx \
    ./birefnet.onnx
WORKDIR /app
COPY requirements.txt ./
RUN pip install --no-cache-dir --require-hashes -r requirements.txt \
    && useradd --system --no-create-home cutout
COPY cut.py serve.py ./
USER cutout
# Stops the build if the service could not read its model.
RUN head -c 1 /model/birefnet.onnx > /dev/null
ENV PYTHONUNBUFFERED=1
EXPOSE 8000
CMD ["python", "serve.py"]
