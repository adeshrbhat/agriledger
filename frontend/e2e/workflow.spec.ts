import { expect, test, type Page } from '@playwright/test'

async function signIn(page: Page, username = 'owner') {
  const password = process.env[username === 'owner' ? 'OWNER_PASSWORD' : 'SUPERVISOR_PASSWORD']
  expect(password, 'Set the local bootstrap password before running browser tests.').toBeTruthy()
  await page.goto('/')
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Password', { exact: true }).fill(password!)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: 'Farm overview' })).toBeVisible()
}

test('owner creates attendance, logs a partial payment and views the statement', async ({ page }) => {
  await signIn(page)
  const name = 'Ramesh browser ' + Date.now()
  await page.getByRole('navigation').getByRole('link', { name: 'Employees' }).click()
  await page.getByRole('button', { name: 'Add employee' }).click()
  const editor = page.getByRole('dialog')
  await editor.getByLabel('Name', { exact: true }).fill(name)
  await editor.getByLabel('Default hourly rate').fill('60.00')
  await editor.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(editor).toHaveCount(0)
  await page.getByRole('link', { name, exact: true }).click()
  await expect(page.getByRole('heading', { name, exact: true })).toBeVisible()

  await page.getByRole('navigation').getByRole('link', { name: 'Tasks & rates' }).click()
  await page.getByRole('button', { name: 'Add task' }).click()
  const task = 'Irrigation browser ' + Date.now()
  const taskEditor = page.getByRole('dialog')
  await taskEditor.getByLabel('Name', { exact: true }).fill(task)
  await taskEditor.getByLabel('Default hourly rate').fill('80')
  await taskEditor.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(taskEditor).toHaveCount(0)

  await page.getByRole('navigation').getByRole('link', { name: 'Attendance', exact: true }).click()
  const attendance = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Quick attendance' }) })
  await attendance.getByLabel('Employee').selectOption({ label: await attendance.getByLabel('Employee').locator('option').filter({ hasText: name }).textContent() ?? '' })
  await attendance.getByLabel('Task').selectOption({ label: task })
  await attendance.getByRole('button', { name: 'Preview wages' }).click()
  await expect(attendance.getByText('₹240.00', { exact: true })).toBeVisible()
  await attendance.getByRole('button', { name: 'Save session' }).click()
  await expect(page.getByRole('row').filter({ hasText: name }).filter({ hasText: '₹240.00' })).toBeVisible()

  await page.getByRole('navigation').getByRole('link', { name: 'Payments', exact: true }).click()
  const payment = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Record payment' }) })
  await payment.getByLabel('Employee').selectOption({ label: await payment.getByLabel('Employee').locator('option').filter({ hasText: name }).textContent() ?? '' })
  await payment.getByLabel('Amount', { exact: true }).fill('100')
  await expect(payment.getByText('₹140.00', { exact: true })).toBeVisible()
  await payment.getByRole('button', { name: 'Record payment' }).click()
  const receipt = page.getByRole('dialog', { name: 'Receipt' })
  await expect(receipt.getByText('₹100.00', { exact: true })).toBeVisible()
  await receipt.getByRole('button', { name: 'Cancel' }).click()

  await page.getByRole('navigation').getByRole('link', { name: 'Financial ledger' }).click()
  await page.getByRole('link', { name, exact: true }).click()
  await expect(page.getByRole('row').filter({ hasText: 'Payment #' })).toContainText('₹140.00')
  await expect(page.getByRole('row').filter({ hasText: 'Session #' })).toContainText('₹240.00')
  await page.getByRole('button', { name: 'Sign out' }).click()
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible()
})

test('mobile supervisor navigation hides financial operations', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await signIn(page, 'supervisor')
  await page.getByRole('button', { name: 'Toggle navigation' }).click()
  const nav = page.getByRole('navigation')
  await expect(nav).toBeVisible()
  await expect(nav.getByRole('link', { name: 'Payments' })).toHaveCount(0)
  await nav.getByRole('link', { name: 'Attendance' }).click()
  await expect(page.getByRole('heading', { name: 'Quick attendance' })).toBeVisible()
  await expect(nav).toBeHidden()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390)
  await page.getByRole('combobox', { name: 'Language' }).selectOption('kn')
  await expect(page.getByRole('heading', { name: 'ತ್ವರಿತ ಹಾಜರಾತಿ' })).toBeVisible()
})

test('offline drafts wait for confirmation and keep conflicts visible', async ({ page, context }) => {
  await signIn(page)
  if (process.env.E2E_REQUIRE_SW === '1') {
    await page.evaluate(async () => { await navigator.serviceWorker.ready })
    expect(await page.evaluate(() => 'serviceWorker' in navigator)).toBe(true)
  }
  const login = await page.request.post('/api/v1/auth/login', { data: { username: 'owner', password: process.env.OWNER_PASSWORD } })
  expect(login.ok()).toBeTruthy()
  const headers = { Authorization: 'Bearer ' + (await login.json()).accessToken }
  const farm = await (await page.request.get('/api/v1/settings', { headers })).json()
  const workerName = 'Offline worker ' + Date.now()
  const taskName = 'Offline task ' + Date.now()
  for (const [path,data] of [
    ['/employees', { name: workerName, joiningDate: farm.today, defaultRate: 60 }],
    ['/tasks', { name: taskName }],
  ] as const) {
    expect((await page.request.post('/api/v1' + path, { headers, data })).ok()).toBeTruthy()
  }
  await page.getByRole('navigation').getByRole('link', { name: 'Attendance', exact: true }).click()
  const form = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Quick attendance' }) })
  const worker = form.getByLabel('Employee').locator('option').filter({ hasText: workerName })
  await expect(worker).toHaveCount(1)
  await form.getByLabel('Employee').selectOption({ label: (await worker.textContent())! })
  await form.getByLabel('Task').selectOption({ label: taskName })

  await context.setOffline(true)
  await expect(page.getByRole('status').filter({ hasText: 'Offline' })).toBeVisible()
  await form.getByRole('button', { name: 'Save offline draft', exact: true }).click()
  await expect(page.getByText('Waiting for server confirmation')).toBeVisible()
  await form.getByLabel('Start time').fill('08:30')
  await form.getByRole('button', { name: 'Save offline draft', exact: true }).click()
  await expect(page.getByText('Waiting for server confirmation')).toHaveCount(2)
  await expect(page.getByRole('row').filter({ hasText: workerName })).toHaveCount(0)

  await context.setOffline(false)
  await expect(page.getByRole('row').filter({ hasText: workerName }).filter({ hasText: '₹180.00' })).toBeVisible()
  await expect(page.getByRole('alert').filter({ hasText: 'already has a session' })).toBeVisible()
  page.once('dialog', popup => { void popup.accept() })
  await page.getByRole('button', { name: 'Discard draft' }).click()
  await expect(page.getByRole('heading', { name: 'Pending attendance drafts' })).toHaveCount(0)
  if (process.env.E2E_REQUIRE_SW === '1') {
    await context.setOffline(true)
    await page.reload({ waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible()
    await expect(page.getByRole('button', { name: 'Sign in' })).toBeDisabled()
    await context.setOffline(false)
  }
})
