// Answers like OpenAI's Responses API, always with the same findings, and hears always the same. For tests only.
import { createServer } from "node:http";
import { greyPng } from "./png.mjs";

const finding = (field, value, confidence, file, evidence) => ({
  field,
  value,
  confidence,
  file,
  evidence,
});

/** The main photo is always the last one, so that a test can tell it from the usual first. */
const answer = (photos) => ({
  mainPhoto: photos,
  findings: [
    finding("MANUFACTURER", "Stand-in Cymbals", "HIGH", 1, "Logo on the bow"),
    finding(
      "PRODUCT_LINE",
      `Scan ${Date.now()}`,
      "HIGH",
      1,
      "Printed under the logo",
    ),
    finding("MODEL_NAME", "Medium", "MEDIUM", 1, "Partly worn"),
    finding("TYPE", "CRASH", "HIGH", 1, "Shape of the profile"),
    finding("FINISH", "Brilliant", "MEDIUM", 1, "Polished surface"),
    finding("SERIAL_NUMBER", "831204", "LOW", 1, "Hard to read"),
    finding("CONDITION_GRADE", "GOOD", "MEDIUM", 1, "Light wear on the logo"),
  ],
});

/** The first two photos show the same cymbal, and every other one a cymbal of its own. */
const groups = (photos) => ({
  groups: Array.from({ length: photos - 1 }, (_, i) => ({
    files: i ? [i + 2] : [1, 2],
    confidence: i ? "MEDIUM" : "HIGH",
    evidence: i ? "Another logo" : "The same stain near the bell",
  })),
});

/**
 * Of several cymbals, only the first one, with its two photos, is read at once, so that a test can
 * see the others follow. They are asked for side by side, so the order of the requests says nothing.
 */
let several = false;
const pause = (milliseconds) =>
  new Promise((resolve) => setTimeout(resolve, milliseconds));

createServer((request, response) => {
  const chunks = [];
  request.on("data", (chunk) => chunks.push(chunk));
  request.on("end", async () => {
    response.setHeader("content-type", "application/json");
    if (request.url.endsWith("/audio/transcriptions")) {
      const sent = Buffer.concat(chunks).toString("latin1");
      // Whether a real recording arrived: WebM files begin with this name of their kind.
      const text = sent.includes("webm") ? "All from the seventies" : "";
      response.end(JSON.stringify({ text }));
      return;
    }
    if (request.url.endsWith("/images/generations")) {
      // An empty room that nobody would take for a real picture: brighter from left to right.
      const room = greyPng(1024, 1536, (x) => 30 + (x / 1024) * 60);
      response.end(
        JSON.stringify({ created: 1, data: [{ b64_json: room.toString("base64") }] }),
      );
      return;
    }
    if (request.method !== "POST" || !request.url.endsWith("/responses")) {
      response.end("{}");
      return;
    }
    const { model, input } = JSON.parse(Buffer.concat(chunks).toString());
    const photos = input[0].content.filter(
      (part) => part.type === "input_image",
    ).length;
    const sorting = JSON.stringify(input).includes("Sort these photos");
    const asked = JSON.stringify(input);
    const found = answer(photos);
    if (asked.includes("about the whole upload:")) {
      found.findings.push(
        finding("NOTES", "From the seventies", "HIGH", 0, "The owner's note"),
      );
    }
    const orienting = asked.includes("Which of these two pictures");
    if (orienting) {
      // Answered at once.
    } else if (sorting) {
      several = true;
    } else if (asked.includes("note from the owner about them")) {
      found.findings.push(
        finding("DIAMETER_INCHES", "20", "HIGH", 0, "The owner's note"),
      );
    } else if (several && photos === 1) {
      await pause(6000);
    }
    // It can't see, so it never knows which way up a photo belongs.
    // Only the smallest cymbal has a weight on the web.
    const weighing = asked.includes("How much does one cymbal of this model weigh");
    const page = "https://maker.test/ten-inches";
    const weights = {
      weights: asked.includes(" 10 inches") ? [{ grams: 300, url: page }] : [],
      thickness: "UNKNOWN",
      alloy: "",
    };
    // Only 14 inches are for sale somewhere in Mexico, twice this model and once a similar one.
    const pricing = asked.includes("What are used cymbals of this model offered for");
    const market = "https://market.test/platillos";
    const offer = (title, price, sameModel) => ({
      title,
      url: market,
      price,
      currency: "MXN",
      used: true,
      condition: "UNKNOWN",
      sameModel,
      offered: "Stand-in 14",
      place: "Puebla",
    });
    const prices = {
      prices: asked.includes(" 14 inches")
        ? [
            offer("Platillo usado uno", 1500, true),
            offer("Platillo usado dos", 1700, true),
            offer("Platillo parecido", 1600, false),
          ]
        : [],
    };
    // A new one of 18 inches is all that shops have.
    const pricingNew = asked.includes("What does a new cymbal of this model cost");
    const newPrices = {
      prices: asked.includes(" 18 inches")
        ? [{ ...offer("Platillo nuevo", 4000, true), used: false }]
        : [],
    };
    const upright = { marking: "", picture: "NEITHER", confidence: "LOW" };
    const text = JSON.stringify(
      weighing
        ? weights
        : pricing
          ? prices
          : pricingNew
          ? newPrices
          : orienting
          ? upright
          : sorting
            ? groups(photos)
            : found,
    );
    const content = [
      { type: "output_text", text, annotations: [], logprobs: [] },
    ];
    response.end(
      JSON.stringify({
        id: "resp_1",
        object: "response",
        created_at: 1,
        model,
        status: "completed",
        error: null,
        incomplete_details: null,
        instructions: null,
        metadata: {},
        tools: [],
        tool_choice: "auto",
        parallel_tool_calls: true,
        temperature: null,
        top_p: null,
        output: [
          ...(weighing || pricing || pricingNew
            ? [
                {
                  type: "web_search_call",
                  id: "ws_1",
                  status: "completed",
                  action: {
                    type: "search",
                    query: "weight",
                    sources: [{ type: "url", url: weighing ? page : market }],
                  },
                },
              ]
            : []),
          {
            type: "message",
            id: "msg_1",
            role: "assistant",
            status: "completed",
            content,
          },
        ],
      }),
    );
  });
}).listen(9911);
