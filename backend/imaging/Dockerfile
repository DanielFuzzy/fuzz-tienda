# libvips with JPEG, PNG, WebP and HEIC support, for development and tests.
FROM ubuntu:26.04
RUN apt-get update \
    && apt-get install -y --no-install-recommends libvips-tools libheif-plugin-libde265 \
    && rm -rf /var/lib/apt/lists/*
ENV VIPS_BLOCK_UNTRUSTED=1
USER nobody
CMD ["sleep", "infinity"]
