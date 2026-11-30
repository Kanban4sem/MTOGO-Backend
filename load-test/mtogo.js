// Load test for MTOGO (#79). How to run it: docs/load-testing.md.
import http from "k6/http";
import { check, sleep } from "k6";
import exec from "k6/execution";
import { Rate } from "k6/metrics";

const STAGE_URL = "https://stage.mtogo.saldic.dev";
const LOCAL_URL = "http://host.docker.internal:8080";
const ACCEPTED_HOSTS = { full: STAGE_URL, smoke: LOCAL_URL };

const FULL_ABORT_SERVER_ERROR_RATE = 0.05;
const FULL_ABORT_P95_MS = 2000;
const TARGET_SERVER_ERROR_RATE = 0.01;
const TARGET_P95_MS = 500;

// The seeded restaurants and the seeded restaurant manager of each.
const RESTAURANT_MANAGERS = {
  "MTOGO Kebab": "kebab@mtogo.example",
  "MTOGO Bakery": "bakery@mtogo.example",
};
const DELIVERY_ADDRESS = {
  street: "Load Test Street 1",
  postalCode: "2800",
  city: "Kongens Lyngby",
};
const REJECTED_SHARE = 0.1;

// Lowercase and without trailing slashes, so only a cosmetic difference is accepted.
function normalise(url) {
  return url.trim().replace(/\/+$/, "").toLowerCase();
}

const PROFILE = __ENV.PROFILE;
if (!(PROFILE in ACCEPTED_HOSTS)) {
  throw new Error(`PROFILE must be "full" or "smoke", not "${PROFILE ?? ""}"`);
}
if (!__ENV.BASE_URL) {
  throw new Error("BASE_URL is required");
}
const BASE_URL = normalise(__ENV.BASE_URL);
if (BASE_URL !== ACCEPTED_HOSTS[PROFILE]) {
  throw new Error(
    `The ${PROFILE} profile only runs against ${ACCEPTED_HOSTS[PROFILE]}, not ${BASE_URL}`,
  );
}

function limitFromEnv(name, fallback) {
  const value = __ENV[name];
  if (value === undefined || value === "") {
    return fallback;
  }
  const number = Number(value);
  if (!Number.isFinite(number) || number <= 0) {
    throw new Error(`${name} must be a positive number, not "${value}"`);
  }
  return number;
}

// Only the smoke profile can lower the abort limits, to show that the abort works.
const ABORT_SERVER_ERROR_RATE =
  PROFILE === "smoke"
    ? limitFromEnv("ABORT_SERVER_ERROR_RATE", FULL_ABORT_SERVER_ERROR_RATE)
    : FULL_ABORT_SERVER_ERROR_RATE;
const ABORT_P95_MS =
  PROFILE === "smoke"
    ? limitFromEnv("ABORT_P95_MS", FULL_ABORT_P95_MS)
    : FULL_ABORT_P95_MS;

// http_req_failed also counts the expected 409s, so the 5xx rate has its own metric.
// It also counts status 0, a timeout or connection error, so a backend that stops answering counts too.
const serverErrors = new Rate("server_errors");

// Steps of 25 users, 2 minutes each, then 10 minutes at 100 and 1 minute down: about 17 minutes.
// The columns are the virtual users of each role at 25, 50, 75 and 100 users (70/20/6/4).
const STEP_USERS = {
  browse: [17, 35, 52, 70],
  customer: [5, 10, 15, 20],
  restaurantManager: [2, 3, 5, 6],
  deliveryAgent: [1, 2, 3, 4],
};

function fullStages(users) {
  return [
    { duration: "5s", target: users[0] },
    { duration: "1m55s", target: users[0] },
    { duration: "5s", target: users[1] },
    { duration: "1m55s", target: users[1] },
    { duration: "5s", target: users[2] },
    { duration: "1m55s", target: users[2] },
    { duration: "5s", target: users[3] },
    { duration: "9m55s", target: users[3] },
    { duration: "1m", target: 0 },
  ];
}

function fullScenario(exec) {
  return {
    executor: "ramping-vus",
    startVUs: 0,
    stages: fullStages(STEP_USERS[exec]),
    exec,
    tags: { role: exec },
  };
}

const scenarios =
  PROFILE === "full"
    ? {
        browse: fullScenario("browse"),
        customer: fullScenario("customer"),
        restaurantManager: fullScenario("restaurantManager"),
        deliveryAgent: fullScenario("deliveryAgent"),
      }
    : // Longer than the first minute, so a lowered limit can abort the run.
      {
        smoke: {
          executor: "constant-vus",
          vus: 1,
          duration: "2m",
          exec: "smoke",
        },
      };

export const options = {
  scenarios,
  thresholds: {
    server_errors: [
      {
        threshold: `rate<=${ABORT_SERVER_ERROR_RATE}`,
        abortOnFail: true,
        delayAbortEval: "1m",
      },
      `rate<${TARGET_SERVER_ERROR_RATE}`,
    ],
    http_req_duration: [
      {
        threshold: `p(95)<=${ABORT_P95_MS}`,
        abortOnFail: true,
        delayAbortEval: "1m",
      },
      `p(95)<${TARGET_P95_MS}`,
    ],
  },
  summaryTrendStats: ["avg", "min", "med", "max", "p(90)", "p(95)", "p(99)"],
};

export function setup() {
  console.log(
    `Profile ${PROFILE} against ${BASE_URL}. Abort limits: 5xx rate above ${ABORT_SERVER_ERROR_RATE} ` +
      `or p95 above ${ABORT_P95_MS} ms, checked after the first minute. Targets: 5xx rate under ` +
      `${TARGET_SERVER_ERROR_RATE} and p95 under ${TARGET_P95_MS} ms.`,
  );
}

// A 409 is what a race between two users for the same order returns.
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 399 }, 409));

function request(method, path, body, token, name) {
  const params = {
    headers: { "Content-Type": "application/json" },
    tags: { name: name ?? path },
  };
  if (token) {
    params.headers.Authorization = `Bearer ${token}`;
  }
  const response = http.request(
    method,
    `${BASE_URL}${path}`,
    body === null ? null : JSON.stringify(body),
    params,
  );
  serverErrors.add(response.status === 0 || response.status >= 500);
  return response;
}

function think() {
  sleep(1 + Math.random() * 2);
}

function pick(items) {
  return items[Math.floor(Math.random() * items.length)];
}

// Each VU keeps its own token per account and logs in again shortly before it expires.
const sessions = {};
const PASSWORDS = {
  "customer@mtogo.example": "SEED_CUSTOMER_PASSWORD",
  "agent@mtogo.example": "SEED_DELIVERY_AGENT_PASSWORD",
  ...Object.fromEntries(
    Object.values(RESTAURANT_MANAGERS).map((email) => [
      email,
      "SEED_RESTAURANT_PASSWORD",
    ]),
  ),
};

// Without a password every login fails and only browsing is tested, so the script refuses to start.
const missingPasswords = [...new Set(Object.values(PASSWORDS))].filter(
  (name) => !__ENV[name],
);
if (missingPasswords.length > 0) {
  throw new Error(
    `Set ${missingPasswords.join(", ")} in this terminal before running the ${PROFILE} profile`,
  );
}

function tokenFor(email) {
  const session = sessions[email];
  if (session && Date.now() < session.expiresAt - 30_000) {
    return session.token;
  }
  const password = __ENV[PASSWORDS[email]];
  const response = request(
    "POST",
    "/v1/users/login",
    { email, password },
    null,
  );
  const isLoggedIn = check(response, { "login: 200": (r) => r.status === 200 });
  think();
  if (!isLoggedIn) {
    delete sessions[email];
    return null;
  }
  const body = response.json();
  sessions[email] = {
    token: body.accessToken,
    expiresAt: Date.parse(body.expiresAt),
  };
  return body.accessToken;
}

function listRestaurants() {
  const response = request("GET", "/v1/restaurants", null, null);
  check(response, { "restaurants: 200": (r) => r.status === 200 });
  think();
  return response.status === 200
    ? response.json().filter((restaurant) => restaurant.acceptsOrders)
    : [];
}

function openMenus(restaurantId) {
  const response = request(
    "GET",
    `/v1/restaurants/${restaurantId}/menus`,
    null,
    null,
    "/v1/restaurants/{id}/menus",
  );
  check(response, { "menus: 200": (r) => r.status === 200 });
  think();
  return response.status === 200 ? response.json() : [];
}

export function browse() {
  const restaurants = listRestaurants();
  if (restaurants.length > 0) {
    openMenus(pick(restaurants).id);
  }
}

function placeOrder() {
  const token = tokenFor("customer@mtogo.example");
  if (!token) {
    return null;
  }
  const restaurants = listRestaurants().filter(
    (restaurant) => restaurant.name in RESTAURANT_MANAGERS,
  );
  if (restaurants.length === 0) {
    return null;
  }
  const items = openMenus(pick(restaurants).id).flatMap((menu) =>
    menu.items.filter((item) => item.available),
  );
  if (items.length === 0) {
    return null;
  }
  const order = {
    lines: [
      {
        menuItemId: pick(items).id,
        quantity: 1 + Math.floor(Math.random() * 3),
      },
    ],
    deliveryAddress: DELIVERY_ADDRESS,
    paymentToken: "tok_visa",
  };
  const response = request("POST", "/v1/orders", order, token);
  check(response, { "place order: 201": (r) => r.status === 201 });
  think();
  return response.status === 201 ? response.json() : null;
}

function pollOrder(orderId) {
  const token = tokenFor("customer@mtogo.example");
  if (!token) {
    return;
  }
  const list = request("GET", "/v1/customer/orders", null, token);
  check(list, { "customer orders: 200": (r) => r.status === 200 });
  think();
  const order = request(
    "GET",
    `/v1/customer/orders/${orderId}`,
    null,
    token,
    "/v1/customer/orders/{id}",
  );
  check(order, { "customer order: 200": (r) => r.status === 200 });
  think();
}

export function customer() {
  const order = placeOrder();
  if (order !== null) {
    pollOrder(order.id);
  }
}

function restaurantOrders(token) {
  const response = request("GET", "/v1/restaurant/orders", null, token);
  check(response, { "restaurant orders: 200": (r) => r.status === 200 });
  think();
  return response.status === 200 ? response.json() : [];
}

// What a PATCH on an order may answer: with other users racing for the order, or with one user alone.
const RACING = [200, 409];
const ALONE = [200];

function checkStatus(response, name, expectedStatuses) {
  check(response, {
    [`${name}: ${expectedStatuses.join(" or ")}`]: (r) =>
      expectedStatuses.includes(r.status),
  });
}

function setRestaurantStatus(token, orderId, status, expectedStatuses) {
  const response = request(
    "PATCH",
    `/v1/restaurant/orders/${orderId}`,
    { status },
    token,
    "/v1/restaurant/orders/{id}",
  );
  checkStatus(response, `restaurant ${status}`, expectedStatuses);
  think();
}

// Iterations take turns between the restaurants, so the work is split evenly however k6 numbers the users.
function restaurantManagerEmail() {
  const emails = Object.values(RESTAURANT_MANAGERS);
  return emails[exec.scenario.iterationInTest % emails.length];
}

function moveRestaurantOrderOn(email) {
  const token = tokenFor(email);
  if (!token) {
    return;
  }
  // A random order, so managers sharing an account don't all race for the same one.
  const actionable = restaurantOrders(token).filter(
    (order) => order.status === "PLACED" || order.status === "ACCEPTED",
  );
  if (actionable.length === 0) {
    return;
  }
  const order = pick(actionable);
  if (order.status === "ACCEPTED") {
    setRestaurantStatus(token, order.id, "READY", RACING);
  } else {
    setRestaurantStatus(
      token,
      order.id,
      Math.random() < REJECTED_SHARE ? "REJECTED" : "ACCEPTED",
      RACING,
    );
  }
}

export function restaurantManager() {
  moveRestaurantOrderOn(restaurantManagerEmail());
}

function deliveryAgentOrders(token) {
  const response = request("GET", "/v1/delivery-agent/orders", null, token);
  check(response, { "delivery agent orders: 200": (r) => r.status === 200 });
  think();
  return response.status === 200 ? response.json() : [];
}

function deliveryAction(token, orderId, action, expectedStatuses) {
  const response = request(
    "PATCH",
    `/v1/delivery-agent/orders/${orderId}`,
    { action },
    token,
    "/v1/delivery-agent/orders/{id}",
  );
  checkStatus(response, `delivery ${action}`, expectedStatuses);
  think();
}

// Delivers an own picked-up order first, then picks up an own ready order, then takes a new one.
export function deliveryAgent() {
  const token = tokenFor("agent@mtogo.example");
  if (!token) {
    return;
  }
  const orders = deliveryAgentOrders(token);
  const own = orders.filter((order) => order.assignedToMe);
  const pickedUp = own.filter((order) => order.status === "PICKED_UP");
  const ready = own.filter((order) => order.status === "READY");
  const unassigned = orders.filter(
    (order) => !order.assignedToMe && order.status === "READY",
  );
  if (pickedUp.length > 0) {
    deliveryAction(token, pick(pickedUp).id, "DELIVER", RACING);
  } else if (ready.length > 0) {
    deliveryAction(token, pick(ready).id, "PICK_UP", RACING);
  } else if (unassigned.length > 0) {
    deliveryAction(token, pick(unassigned).id, "TAKE", RACING);
  }
}

// The restaurant IDs differ between environments, so the manager is found by the restaurant's name.
// Undefined when the restaurant isn't one of the seeded ones.
function restaurantManagerFor(restaurantId, restaurants) {
  const restaurant = restaurants.find((listed) => listed.id === restaurantId);
  return restaurant && RESTAURANT_MANAGERS[restaurant.name];
}

// One user walks one order through every role, so each step must succeed.
export function smoke() {
  browse();
  const restaurants = listRestaurants();
  const order = placeOrder();
  if (!check(order, { "smoke: order placed": (placed) => placed !== null })) {
    return;
  }
  const orderId = order.id;
  pollOrder(orderId);

  const managerEmail = restaurantManagerFor(order.restaurantId, restaurants);
  if (
    !check(managerEmail, {
      "smoke: restaurant manager found": (email) => email !== undefined,
    })
  ) {
    return;
  }
  const restaurantToken = tokenFor(managerEmail);
  setRestaurantStatus(restaurantToken, orderId, "ACCEPTED", ALONE);
  setRestaurantStatus(restaurantToken, orderId, "READY", ALONE);

  const agentToken = tokenFor("agent@mtogo.example");
  deliveryAction(agentToken, orderId, "TAKE", ALONE);
  deliveryAction(agentToken, orderId, "PICK_UP", ALONE);
  deliveryAction(agentToken, orderId, "DELIVER", ALONE);
}
