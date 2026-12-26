// Hands out received emails like Resend. The id of an email is also its order. For tests only.
import { readFileSync } from 'node:fs';
import { createServer } from 'node:http';

const photo = readFileSync('/cymbal.png');
const attachment = {
  id: 'photo',
  filename: 'cymbal.png',
  size: photo.length,
  content_type: 'image/png',
  content_disposition: 'attachment',
  content_id: null,
};

createServer((request, response) => {
  const [, order, attachments] =
    /^\/emails\/receiving\/([^/?]+)(\/attachments)?/.exec(request.url) ?? [];
  if (request.url === '/photo') {
    response.end(photo);
    return;
  }
  response.setHeader('content-type', 'application/json');
  const answer = attachments
    ? { data: [{ ...attachment, download_url: 'http://mail:9913/photo' }] }
    : order
      ? {
          from: 'Ana <ana@example.com>',
          subject: `Fwd: ${order}`,
          html: `<p>Order number: ${order}</p><p>Item price: US $310.00</p>`,
          authentication: { spf: 'pass', dkim: 'pass', dmarc: 'pass' },
          attachments: [attachment],
        }
      : {};
  response.end(JSON.stringify(answer));
}).listen(9913);
