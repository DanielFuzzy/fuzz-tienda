import { Language } from '../../shared/i18n/i18n';
import { Responsible } from './privacy';

/**
 * The privacy notice, with what Article 15 of the Mexican law (LFPDPPP of 2025) asks for. It is one
 * text per language instead of many phrases, so that it can be read and reviewed as a whole.
 *
 * It describes what the shop really does. Whoever makes the shop keep, use or pass on other data
 * changes this text and the date, see docs/adr/0064-privacy-notice.md.
 */
export const UPDATED = '2026-12-31';

export interface Section {
  title: string;
  paragraphs?: string[];
  points?: string[];
  after?: string[];
}

export function noticeText(language: Language, who: Responsible): Section[] {
  return language === 'es' ? spanish(who) : english(who);
}

/** The short version, for where data is asked for. */
export function shortText(language: Language, who: Responsible): string[] {
  return language === 'es'
    ? [
        `${who.name}, con domicilio en ${who.address}, es responsable de tus datos personales.`,
        'Usamos tu nombre, tu correo, lo que guardas u ofreces y los datos de tus compras para llevar tu cuenta, atender tus ofertas y pedidos y entregarlos. Son necesarios para eso. No pedimos datos sensibles ni usamos tus datos para publicidad.',
        `Para limitar su uso puedes borrar tu cuenta cuando quieras o escribir a ${who.email}.`,
      ]
    : [
        `${who.name}, at ${who.address}, is responsible for your personal data.`,
        'We use your name, your email, what you save or offer and the details of your purchases to keep your account, answer your offers and orders, and deliver them. They are needed for that. We ask for no sensitive data and do not use your data for advertising.',
        `To limit their use you can delete your account at any time or write to ${who.email}.`,
      ];
}

function spanish(who: Responsible): Section[] {
  return [
    {
      title: 'Quién es responsable de tus datos',
      paragraphs: [
        `${who.name}, con domicilio en ${who.address}, es responsable de los datos personales que se tratan en Fuzz Tienda. Para cualquier asunto sobre tus datos, escribe a ${who.email}, donde se atienden estas solicitudes.`,
      ],
    },
    {
      title: 'Qué datos usamos',
      points: [
        'Tu cuenta: nombre, correo, idioma y las fechas en que la creaste y en que entraste por última vez. Si usas contraseña, guardamos solo una huella de ella, con la que no se puede leer.',
        'Si entras con Google: el nombre, el correo y el identificador de tu cuenta que Google nos confirma. Nunca recibimos tu contraseña de Google.',
        'Lo que haces en la tienda: tus favoritos, tu carrito y las ofertas y mensajes que envías.',
        'Tus compras: lo que compraste, cuánto pagaste, el estado del pago y del envío, y el nombre, correo, teléfono y dirección de entrega que indiques al pagar.',
        'Lo que nos escribas por correo, WhatsApp o Messenger.',
        'La dirección de internet (IP) de tu conexión, para hacer funcionar la página y frenar intentos repetidos de entrar a una cuenta.',
      ],
      after: [
        'No pedimos datos personales sensibles. Por favor no los incluyas en tus mensajes. El número de tu tarjeta lo recibe solo Stripe, en su propia página: nosotros nunca lo vemos ni lo guardamos.',
        'Puedes ver la colección sin crear una cuenta.',
      ],
    },
    {
      title: 'Para qué los usamos',
      paragraphs: [
        'Usamos tus datos solo para lo que hace falta para darte el servicio que pides:',
      ],
      points: [
        'crear y proteger tu cuenta;',
        'guardar tus favoritos y tu carrito;',
        'responder tus ofertas y mensajes;',
        'cobrar, entregar y, si corresponde, devolver tus compras;',
        'enviarte correos sobre tu cuenta, tus ofertas y tus pedidos;',
        'cumplir obligaciones legales, como las fiscales.',
      ],
      after: [
        'No tenemos otras finalidades que requieran tu consentimiento por separado: no usamos tus datos para publicidad, no hacemos perfiles y no los vendemos.',
      ],
    },
    {
      title: 'Con quién los compartimos',
      paragraphs: [
        'Algunas empresas reciben los datos que necesitan para que la tienda funcione. Pueden estar fuera de México.',
      ],
      points: [
        'Railway, donde se alojan la página y sus datos.',
        'Resend, que envía los correos de la tienda.',
        'Stripe, que cobra los pagos en línea y calcula los impuestos.',
        'La empresa de paquetería que lleva tu pedido.',
        'Google, si entras con tu cuenta de Google. Su botón se carga en las páginas para entrar y para crear una cuenta, así que ahí Google recibe datos de tu conexión.',
        'Meta, si decides escribirnos por WhatsApp o Messenger.',
        'Las autoridades, cuando la ley nos obligue.',
      ],
      after: [
        'Lo que se entrega a Stripe y a la paquetería es necesario para cumplir tu compra, y por eso la ley no exige tu consentimiento adicional. No hacemos otras transferencias que lo requieran; si eso cambiara, te lo pediríamos antes.',
      ],
    },
    {
      title: 'Cuánto tiempo los guardamos',
      paragraphs: [
        'Guardamos los datos de tu cuenta mientras la tengas. Al borrarla se eliminan la cuenta, tus favoritos, tu carrito y tus ofertas. Los pedidos pagados o en proceso se conservan, con sus datos de contacto y de entrega pero sin relación con una cuenta, el tiempo necesario para cumplir obligaciones legales y atender reclamaciones.',
      ],
    },
    {
      title: 'Cómo limitar su uso o retirar tu consentimiento',
      points: [
        'Borra tu cuenta cuando quieras en “Mi cuenta”.',
        'Quita favoritos y artículos del carrito, y retira las ofertas que siguen abiertas.',
        'Entra con correo y contraseña en lugar de Google.',
        `Escribe a ${who.email} para pedir que limitemos el uso de tus datos o para retirar tu consentimiento.`,
      ],
      after: [
        'Retirarlo no cambia lo que ya se hizo, y no siempre podremos dejar de usar un dato de inmediato, por ejemplo si hay un pedido en curso o una obligación legal.',
      ],
    },
    {
      title: 'Tus derechos de acceso, rectificación, cancelación y oposición (ARCO)',
      paragraphs: [
        `Tienes derecho a saber qué datos tuyos tenemos, a corregirlos, a pedir que los cancelemos y a oponerte a su uso. Envía tu solicitud a ${who.email} con:`,
      ],
      points: [
        'tu nombre y un correo, domicilio u otro medio para responderte;',
        'un documento que acredite tu identidad o, si actúas por otra persona, la de ambos y tu representación;',
        'el derecho que quieres ejercer o lo que solicitas;',
        'una descripción clara de los datos de que se trata, salvo que solo pidas acceso;',
        'si pides una corrección, el dato correcto y el documento que lo respalde;',
        'cualquier cosa que ayude a encontrar tus datos, como el correo de tu cuenta o el número de un pedido.',
      ],
      after: [
        'Te responderemos en un máximo de 20 días hábiles y, si procede, lo haremos efectivo dentro de los 15 días hábiles siguientes. Cada plazo puede ampliarse una sola vez por un periodo igual, si el caso lo justifica. Es gratis; solo podrían cobrarse copias o envíos. Los datos que pidas se entregan por correo electrónico.',
        'Si no respondemos o no estás conforme con la respuesta, puedes acudir a la Secretaría Anticorrupción y Buen Gobierno. Después de una respuesta tienes 15 días hábiles para hacerlo.',
      ],
    },
    {
      title: 'Cookies y lo que se guarda en tu navegador',
      points: [
        'Una cookie que mantiene tu sesión abierta y otra que protege los formularios. Son necesarias.',
        'Si encuentras un regalo en las vitrinas, una cookie con un número al azar, durante 180 días, para recordar que es tuyo.',
        'Tus preferencias y lo que estabas viendo, como el idioma, la música y los filtros de la colección.',
      ],
      after: [
        'No usamos cookies de publicidad ni de medición de visitas. El botón de Google puede usar las suyas.',
      ],
    },
    {
      title: 'Cambios a este aviso',
      paragraphs: [
        'Si este aviso cambia, publicaremos la nueva versión en esta misma página, con la fecha de su última actualización.',
      ],
    },
  ];
}

function english(who: Responsible): Section[] {
  return [
    {
      title: 'Who is responsible for your data',
      paragraphs: [
        `${who.name}, at ${who.address}, is responsible for the personal data used in Fuzz Tienda. For anything about your data, write to ${who.email}, where these requests are handled.`,
      ],
    },
    {
      title: 'What data we use',
      points: [
        'Your account: name, email, language, and the dates when you created it and last signed in. If you use a password, we only keep a fingerprint of it that cannot be read back.',
        'If you sign in with Google: the name, email and account identifier that Google confirms to us. We never receive your Google password.',
        'What you do in the shop: your favorites, your cart, and the offers and messages you send.',
        'Your purchases: what you bought, what you paid, the state of the payment and the delivery, and the name, email, phone and delivery address you give when paying.',
        'What you write to us by email, WhatsApp or Messenger.',
        'The internet (IP) address of your connection, to run the page and to stop repeated attempts to get into an account.',
      ],
      after: [
        'We ask for no sensitive personal data. Please leave it out of your messages. Only Stripe receives your card number, on its own page: we never see or keep it.',
        'You can look at the collection without an account.',
      ],
    },
    {
      title: 'What we use it for',
      paragraphs: ['We use your data only for what it takes to give you the service you ask for:'],
      points: [
        'to create and protect your account;',
        'to keep your favorites and your cart;',
        'to answer your offers and messages;',
        'to charge, deliver and, where it applies, refund your purchases;',
        'to send you emails about your account, your offers and your orders;',
        'to meet legal obligations, such as taxes.',
      ],
      after: [
        'We have no other purposes that need your separate consent: we do not use your data for advertising, we build no profiles and we do not sell it.',
      ],
    },
    {
      title: 'Who we share it with',
      paragraphs: [
        'Some companies receive the data they need to make the shop work. They may be outside Mexico.',
      ],
      points: [
        'Railway, which hosts the page and its data.',
        'Resend, which sends the emails of the shop.',
        'Stripe, which charges online payments and works out taxes.',
        'The parcel company that carries your order.',
        'Google, if you sign in with your Google account. Its button loads on the pages for signing in and creating an account, so Google receives data about your connection there.',
        'Meta, if you choose to write to us on WhatsApp or Messenger.',
        'The authorities, when the law obliges us.',
      ],
      after: [
        'What Stripe and the parcel company receive is needed to fulfil your purchase, so the law does not ask for your additional consent. We make no other transfers that need it; if that changed, we would ask you first.',
      ],
    },
    {
      title: 'How long we keep it',
      paragraphs: [
        'We keep the data of your account for as long as you have it. Deleting it removes the account, your favorites, your cart and your offers. Orders that are paid or under way stay, with their contact and delivery details but not tied to an account, for as long as needed to meet legal obligations and handle claims.',
      ],
    },
    {
      title: 'How to limit its use or withdraw your consent',
      points: [
        'Delete your account at any time in “My account”.',
        'Remove favorites and items in your cart, and withdraw offers that are still open.',
        'Sign in with an email and a password instead of Google.',
        `Write to ${who.email} to ask us to limit the use of your data or to withdraw your consent.`,
      ],
      after: [
        'Withdrawing it does not change what was already done, and we cannot always stop using something right away, for example with an order under way or a legal obligation.',
      ],
    },
    {
      title: 'Your rights of access, rectification, cancellation and opposition (ARCO)',
      paragraphs: [
        `You have the right to know what data we have about you, to correct it, to ask us to cancel it and to oppose its use. Send your request to ${who.email} with:`,
      ],
      points: [
        'your name and an email, address or other way to answer you;',
        'a document that proves who you are or, if you act for somebody else, both identities and your authority to act;',
        'the right you want to use, or what you ask for;',
        'a clear description of the data concerned, unless you only ask for access;',
        'for a correction, the right information and a document that supports it;',
        'anything that helps to find your data, such as the email of your account or an order number.',
      ],
      after: [
        'We answer within 20 business days at most and, where it applies, carry it out within the 15 business days that follow. Each period can be extended once by the same length if the case justifies it. It is free; only copies or shipping could be charged. The data you ask for is delivered by email.',
        'If we do not answer, or you disagree with the answer, you can turn to the Secretaría Anticorrupción y Buen Gobierno, the Mexican authority. After an answer you have 15 business days to do so.',
      ],
    },
    {
      title: 'Cookies and what your browser keeps',
      points: [
        'One cookie that keeps you signed in and another that protects the forms. They are necessary.',
        'If you find a gift in the display cases, a cookie with a random number, for 180 days, to remember that it is yours.',
        'Your preferences and what you were looking at, such as language, music and the filters of the collection.',
      ],
      after: [
        'We use no cookies for advertising or for measuring visits. Google’s button may use its own.',
      ],
    },
    {
      title: 'Changes to this notice',
      paragraphs: [
        'If this notice changes, we publish the new version on this same page, with the date of its last update.',
      ],
    },
  ];
}
