"""Mobile browser acceptance. Run on the disposable seeded stack before the load tests."""
import os
from datetime import timedelta
from playwright.sync_api import sync_playwright, expect
from live import call, ok, login, sql, PASSWORD


def main():
    origin = os.environ.get("RMS_WEB_URL", "http://localhost:5173")
    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel=os.environ.get("RMS_BROWSER", "msedge"))
        page = browser.new_page(viewport={"width":390,"height":844}, is_mobile=True, ignore_https_errors=True)
        page.goto(origin+"/login")
        page.get_by_label("账号").fill("demo.peer")
        page.get_by_label("密码", exact=True).fill(PASSWORD)
        page.get_by_role("button", name="登录",exact=True).click()
        page.wait_for_url("**/me")
        page.goto(origin+"/seats")
        page.get_by_role("button",name="查询座位").click()
        page.get_by_role("button", name="A01 · 空闲").click()
        page.get_by_role("button", name="确认预约").click()
        expect(page.get_by_role("status")).to_contain_text("预约成功")
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
        page.get_by_text("查看我的预约",exact=True).click()
        rid=sql("SELECT MAX(id) FROM reservation WHERE user_id=3 AND status='PENDING'")
        # Move the test reservation into its arrival window instead of making the browser wait overnight.
        sql(f"UPDATE reservation SET start_at=NOW()-INTERVAL 1 MINUTE,checkin_deadline=NOW()+INTERVAL 14 MINUTE WHERE id={int(rid)}")
        ok(call("PUT","/admin/rooms/1/check-in-code",login("demo.admin"),json={"code":"561802"}))
        page.locator(f'a[href="/check-in?id={rid}"]').first.click()
        page.get_by_label("现场签到码").fill("561802")
        page.get_by_role("button",name="签到",exact=True).click()
        expect(page.get_by_role("status")).to_contain_text("签到成功")
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
        page.get_by_role("button",name="签退",exact=True).click()
        expect(page.get_by_role("status")).to_contain_text("签退成功")
        browser.close()
    print("PASS: mobile 390px login, choose seat, book, open own record, check in and out")


if __name__=="__main__":
    main()
