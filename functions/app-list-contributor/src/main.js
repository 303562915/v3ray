import { createHash } from "node:crypto";

const DATABASE_ID = "app-list";
const TABLE_ID = "packages";
const MAX_BODY_BYTES = 64 * 1024;
const MAX_PACKAGES = 100;
const WRITE_CONCURRENCY = 10;
const PACKAGE_NAME_PATTERN = /^[A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z_][A-Za-z0-9_]*)+$/;

function isPackageName(value) {
  return typeof value === "string" &&
    value.length <= 255 &&
    PACKAGE_NAME_PATTERN.test(value);
}

export default async ({ req, res, error }) => {
  if (req.method !== "POST") {
    return res.json({ error: "method_not_allowed" }, 405);
  }

  if (typeof req.body !== "string" || Buffer.byteLength(req.body, "utf8") > MAX_BODY_BYTES) {
    return res.json({ error: "invalid_request" }, 400);
  }

  let payload;
  try {
    payload = JSON.parse(req.body);
  } catch {
    return res.json({ error: "invalid_request" }, 400);
  }

  if (
    !payload ||
    !Array.isArray(payload.packages) ||
    payload.packages.length < 1 ||
    payload.packages.length > MAX_PACKAGES ||
    !payload.packages.every(isPackageName)
  ) {
    return res.json({ error: "invalid_packages" }, 400);
  }

  const packages = [...new Set(payload.packages)];
  // A selection is a statement about the apps that use the proxy right now, so unticking an app
  // has to retract its package name instead of leaving it in the table forever.
  const withdraw = payload.action === "withdraw";
  const endpoint = process.env.APPWRITE_FUNCTION_API_ENDPOINT?.replace(/\/$/, "");
  const projectId = process.env.APPWRITE_FUNCTION_PROJECT_ID;
  const apiKey = process.env.APP_LIST_WRITE_API_KEY;
  if (!endpoint || !projectId || !apiKey) {
    error("Appwrite function runtime credentials are unavailable");
    return res.json({ error: "storage_unavailable" }, 503);
  }

  const url = `${endpoint}/tablesdb/${DATABASE_ID}/tables/${TABLE_ID}/rows`;
  for (let offset = 0; offset < packages.length; offset += WRITE_CONCURRENCY) {
    const group = packages.slice(offset, offset + WRITE_CONCURRENCY);
    const results = await Promise.all(group.map(async (packageName) => {
      const rowId = createHash("sha256").update(packageName).digest("hex").slice(0, 32);
      try {
        if (withdraw) {
          const response = await fetch(`${url}/${rowId}`, {
            method: "DELETE",
            headers: {
              "X-Appwrite-Project": projectId,
              "X-Appwrite-Key": apiKey,
            },
          });
          // 404 means the row is already gone, which is the state this request asks for.
          return { accepted: response.ok || response.status === 404, status: response.status };
        }
        const response = await fetch(url, {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "X-Appwrite-Project": projectId,
            "X-Appwrite-Key": apiKey,
          },
          body: JSON.stringify({ rowId, data: { packageName } }),
        });
        return {
          accepted: response.ok || response.status === 409,
          status: response.status,
        };
      } catch {
        return { accepted: false, status: 0 };
      }
    }));

    const rejected = results.find((result) => !result.accepted);
    if (rejected) {
      error(withdraw ? "Appwrite rejected a package-list withdrawal" : "Appwrite rejected a package-list write");
      return res.json({ error: "storage_unavailable" }, 502);
    }
  }

  return res.json(withdraw ? { withdrawn: packages.length } : { accepted: packages.length });
};
