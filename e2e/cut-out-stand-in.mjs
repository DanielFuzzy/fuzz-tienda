// Answers like the service in the folder "cutout", always with a disc in the middle. For tests
// only: the real one needs about 3 GB of memory. CI checks it by itself.
import { createServer } from 'node:http';
import { greyPng } from './png.mjs';

const PREVIEW = 'UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA';

/** As large as the photo. A PNG has its size at a fixed place. */
const mask = (photo) => {
  const width = photo.readUInt32BE(16);
  const height = photo.readUInt32BE(20);
  const radius = Math.min(width, height) * 0.4;
  return greyPng(width, height, (x, y) =>
    Math.hypot(x - width / 2, y - height / 2) < radius ? 255 : 0,
  ).toString('base64');
};

createServer((request, response) => {
  const chunks = [];
  request.on('data', (chunk) => chunks.push(chunk));
  request.on('end', () => {
    response.setHeader('content-type', 'application/json');
    if (request.method !== 'POST') {
      response.end('{}');
      return;
    }
    if (request.headers.authorization !== 'Bearer stand-in-token') {
      response.statusCode = 401;
    }
    response.end(
      JSON.stringify({
        width: 1200,
        height: 1200,
        subjectShare: 0.6,
        rimInSight: 0.93,
        roundness: 0.99,
        holeFound: true,
        edgeWidth: 1.3,
        fingerprint: 'f1f0e2decece8f1f',
        pair: false,
        leftOut: 0.01,
        mask: mask(Buffer.concat(chunks)),
        preview: PREVIEW,
      }),
    );
  });
}).listen(9912);
