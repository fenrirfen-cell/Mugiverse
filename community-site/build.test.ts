import assert from "node:assert/strict";
import { test } from "node:test";
import { apkKeyHash, markdown } from "./build.ts";

test("markdown subset renders and escapes", () => {
  const html = markdown("# Title\n\nHello **world** <script>\n\n- one\n- two\n\n| a | b |\n|---|---|\n| 1 | 2 |\n");
  assert.ok(html.includes("<h1>Title</h1>"));
  assert.ok(html.includes("<strong>world</strong> &lt;script&gt;"));
  assert.ok(html.includes("<ul><li>one</li><li>two</li></ul>"));
  assert.ok(html.includes("<td>1</td><td>2</td>"));
});

test("signing fingerprint becomes the Android passkey origin hash", () => {
  const fp = "00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF";
  assert.equal(apkKeyHash(fp), "ABEiM0RVZneImaq7zN3u_wARIjNEVWZ3iJmqu8zd7v8");
  assert.throws(() => apkKeyHash("nope"));
});
