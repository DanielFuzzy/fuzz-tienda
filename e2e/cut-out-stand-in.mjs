// Answers like the service in the folder "cutout", always with the same tiny picture. For tests
// only: the real one needs about 3 GB of memory. CI checks it by itself.
import { createServer } from 'node:http';

const PREVIEW = 'UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA';

createServer((request, response) => {
  request.resume();
  request.on('end', () => {
    response.setHeader('content-type', 'application/json');
    if (request.method === 'POST' && request.headers.authorization !== 'Bearer stand-in-token') {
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
        mask: PREVIEW,
        preview: PREVIEW,
      }),
    );
  });
}).listen(9912);
