// Business case: a console user activates an LLM provider, creates an
// agent, and has a conversation with it. Uses the `consolePage` fixture
// (see e2e/fixtures.js) because these panels only exist for a non-admin
// console user, who a tenant-admin never becomes.
//
// Nav split: Providers/Agents/Playground used to all live on "/"; each is
// now its own route (see AppShell.js), so every test here navigates
// explicitly instead of relying on `consolePage` landing on the right panel.
const {
  test,
  expect,
  signupTenant,
  createConsoleUser,
  loginAndSetPermanentPassword,
  pickCustomSelect,
} = require("../fixtures");

test.describe("Providers, agents, and chat", () => {
  test("an invalid provider API key is rejected with a clear error", async ({ consolePage: page }) => {
    await page.goto("/providers");
    await pickCustomSelect(page, page.getByTestId("provider-activate-select"), "ANTHROPIC");
    await page.fill('input[placeholder="API key"]', "sk-ant-definitely-not-a-real-key");
    await page.click('button:has-text("Activate")');
    await expect(page.locator(".error-box")).toBeVisible({ timeout: 30_000 });
  });

  test("creating an agent without an active provider is blocked client-side", async ({ consolePage: page }) => {
    await page.goto("/agents");
    await page.fill('section:has-text("Agents") input[type="text"] >> nth=0', "Blocked Agent");
    await page.click('button:has-text("Create agent")');
    await expect(page.getByText("Activate a provider above first.")).toBeVisible();
  });

  // Requires a real, working Anthropic API key - this is the only spec file
  // in the suite that talks to a real upstream LLM, so it's opt-in rather
  // than part of the default run. Set E2E_ANTHROPIC_API_KEY to enable it.
  //
  // Deliberately takes `{ page, request }` rather than the `consolePage`
  // fixture: `consolePage` signs up a fresh tenant as part of fixture
  // resolution, which happens BEFORE this test's body (and therefore
  // before the skip check below) ever runs - meaning every skipped run of
  // this test would still burn one of SignupRateLimiter's 5-per-hour
  // attempts for nothing. Signing up manually after the skip check avoids
  // that - see e2e/README.md's rate-limit note for why this matters.
  test("activate a provider, create an agent, and chat with it", async ({ page, request }) => {
    test.skip(!process.env.E2E_ANTHROPIC_API_KEY, "Set E2E_ANTHROPIC_API_KEY to run this test.");

    const tenant = await signupTenant(request);
    const consoleUser = await createConsoleUser(request, tenant);
    await loginAndSetPermanentPassword(page, {
      username: consoleUser.username,
      temporaryPassword: consoleUser.temporaryPassword,
      newPassword: consoleUser.permanentPassword,
    });

    await page.goto("/providers");
    await page.fill('input[placeholder="API key"]', process.env.E2E_ANTHROPIC_API_KEY);
    await page.click('button:has-text("Activate")');
    await expect(page.locator(".success-box")).toContainText("activated successfully");

    await page.goto("/agents");
    await page.fill('section:has-text("Agents") input[type="text"] >> nth=0', "E2E Chat Agent");
    await page.fill("textarea", "You are a terse test assistant. Reply with exactly one short sentence.");
    await page.click('button:has-text("Create agent")');
    await expect(page.locator(".success-box")).toContainText("created");

    // The "Chat →" link on the freshly created agent's row is the real,
    // product-intended path into the Playground - not a direct goto - since
    // it's also how a real person would get there, carrying the agent id via
    // the ?agent= query param.
    const agentRow = page.locator(".list-item", { hasText: "E2E Chat Agent" });
    await agentRow.getByRole("link", { name: "Chat →" }).click();
    await expect(page).toHaveURL(/\/playground\?agent=/);

    await expect(page.getByRole("heading", { name: /Chat — E2E Chat Agent/ })).toBeVisible();
    await page.fill('input[placeholder="Ask something…"]', "Say hello in one short sentence.");
    await page.click('button:has-text("Send")');

    // Streamed response - wait for the assistant turn to contain real text
    // rather than a fixed sleep, since streaming duration varies with the
    // model.
    await expect(page.locator(".chat-turn").last()).not.toHaveText("", { timeout: 60_000 });
    await expect(page.locator(".error-box")).toHaveCount(0);
  });
});
