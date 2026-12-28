"""Run against a disposable local Ledger instance, using synthetic users."""
import os
import secrets
from playwright.sync_api import expect, sync_playwright

host = 'http://127.0.0.1:8080'
with sync_playwright() as playwright:
    browser = playwright.chromium.launch(executable_path=os.getenv("CHROME_BIN"))
    page = browser.new_page(viewport={"width": 1360, "height": 920})
    page.goto(host)
    assert page.request.get(host + '/api/statement').status == 401
    name = secrets.token_hex(8)
    password = secrets.token_hex(12)

    def authenticate(user, button):
        page.locator('[name=username]').fill(user)
        page.locator('[name=password]').fill(password)
        page.get_by_text(button, exact=True).click()
        expect(page.locator('#desk')).to_be_visible()

    authenticate(name, 'Create demo account')
    for source, target, amount in [('Daily','Travel','140.75'),('Reserve','Daily','75'),('Daily','Reserve','20')]:
        page.locator('[name=debit]').select_option(source)
        page.locator('[name=credit]').select_option(target)
        page.locator('[name=amount]').fill(amount)
        page.get_by_text('Transfer funds', exact=False).click()
        expect(page.locator('[name=amount]')).to_have_value('')
    expect(page.locator('.entry')).to_have_count(3)
    page.reload()
    expect(page.locator('.entry')).to_have_count(3)
    page.screenshot(path='docs/ledger.png',full_page=True)
    page.set_viewport_size({'width':390,'height':844})
    assert page.evaluate('document.documentElement.scrollWidth') == 390
    page.locator('[name=amount]').fill('1500')
    page.get_by_text('Transfer funds', exact=False).click()
    expect(page.get_by_role('status')).to_contain_text('Insufficient')
    page.get_by_text('Sign out').click()
    expect(page.locator('#welcome')).to_be_visible()
    authenticate(secrets.token_hex(8), 'Create demo account')
    expect(page.locator('#empty')).to_be_visible()
    page.get_by_text('Sign out').click()
    expect(page.locator('#welcome')).to_be_visible()
    authenticate(name, 'Sign in')
    expect(page.locator('.entry')).to_have_count(3)
    browser.close()
    print('Browser checks passed')
