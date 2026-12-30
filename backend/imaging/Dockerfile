# libvips for pictures and FFmpeg for sounds, for development and tests.
# The step below is the same in both files, so that Docker keeps it only once. FFmpeg brings a compiler
# for graphics cards (200 MB) that sound never needs. The check shows whether it still runs without.
FROM ubuntu:26.04
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates libvips-tools libheif-plugin-libde265 ffmpeg \
    && dpkg --purge --force-depends mesa-libgallium libllvm22 libz3-4 \
    && ffmpeg -version > /dev/null && ffprobe -version > /dev/null && vips --version > /dev/null \
    && rm -rf /var/lib/apt/lists/*
ENV VIPS_BLOCK_UNTRUSTED=1
USER nobody
CMD ["sleep", "infinity"]
