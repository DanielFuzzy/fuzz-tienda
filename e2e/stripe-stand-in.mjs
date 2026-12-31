// Plays Stripe: keeps payment pages, shows one with a button, and announces the payment with a real
// signature. For tests only.
import { createHmac } from 'node:crypto';
import { createServer } from 'node:http';

const sessions = new Map();

async function announce(session) {
  const event = JSON.stringify({
    id: `evt_${session.id}`,
    object: 'event',
    type: 'checkout.session.completed',
    data: { object: session },
  });
  const now = Math.floor(Date.now() / 1000);
  const signature = createHmac('sha256', process.env.WEBHOOK_SECRET)
    .update(`${now}.${event}`)
    .digest('hex');
  await fetch('http://app:8080/api/payments/stripe/webhook', {
    method: 'POST',
    headers: {
      'content-type': 'application/json',
      'stripe-signature': `t=${now},v1=${signature}`,
    },
    body: event,
  });
}

function create(form) {
  const id = `cs_test_${sessions.size + 1}`;
  const session = {
    id,
    object: 'checkout.session',
    url: `http://localhost:9914/pay/${id}`,
    status: 'open',
    payment_status: 'unpaid',
    amount_total: Number(form.get('line_items[0][price_data][unit_amount]')),
    currency: form.get('line_items[0][price_data][currency]'),
    metadata: { order_id: form.get('metadata[order_id]') },
    success_url: form.get('success_url'),
    cancel_url: form.get('cancel_url'),
  };
  sessions.set(id, session);
  return session;
}

createServer(async (request, response) => {
  const [, kind, id, action] =
    /^\/(?:v1\/checkout\/)?(sessions|pay)(?:\/([^/?]+))?(?:\/(\w+))?/.exec(request.url) ?? [];
  const session = sessions.get(id);
  if (kind === 'pay' && request.method === 'POST') {
    Object.assign(session, {
      status: 'complete',
      payment_status: 'paid',
      url: null,
      payment_intent: `pi_${id}`,
      customer_details: { email: 'ana@example.com', name: 'Ana', phone: null },
    });
    await announce(session);
    response.writeHead(303, { location: session.success_url }).end();
  } else if (kind === 'pay') {
    response.setHeader('content-type', 'text/html; charset=utf-8');
    response.end(
      `<h1>${session.amount_total} ${session.currency}</h1><a href="${session.cancel_url}">Back</a>` +
        '<form method="post"><button>Pay</button></form>',
    );
  } else if (kind === 'sessions') {
    let body = '';
    for await (const part of request) body += part;
    const answer = id ? session : create(new URLSearchParams(body));
    if (action === 'expire') Object.assign(session, { status: 'expired', url: null });
    response.setHeader('content-type', 'application/json');
    response.end(JSON.stringify(answer));
  } else {
    response.end('{}');
  }
}).listen(9914);
