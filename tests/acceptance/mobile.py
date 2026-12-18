"""Mobile browser acceptance. Run on the disposable seeded stack before the load tests."""
import os
from datetime import datetime, timedelta
from uuid import uuid4
from playwright.sync_api import sync_playwright, expect
from live import call, ok, login, sql, PASSWORD, TZ, door_code


def main():
    origin = os.environ.get("RMS_WEB_URL", "http://localhost:5173")
    identifier = uuid4().hex[:12]
    account = "mobile." + identifier
    user = ok(call("POST", "/auth/register", json={"account": account, "name": "Mobile Test", "password": PASSWORD}))["id"]
    tomorrow = (datetime.now(TZ) + timedelta(days=1)).date()
    # A separate room keeps this test independent of shared seat and room-code fixtures.
    room = int(sql(f"INSERT INTO study_room(building_id,name,floor) VALUES(1,'Mobile {identifier}','1F'); SELECT LAST_INSERT_ID();"))
    sql(f"INSERT INTO seat(room_id,seat_no) VALUES({room},'M01'); INSERT INTO opening_rule(room_id,weekday,start_time,end_time,valid_from) VALUES({room},{tomorrow.isoweekday()},'14:00','18:00','{tomorrow}')")
    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel=os.environ.get("RMS_BROWSER", "msedge"))
        page = browser.new_page(viewport={"width":390,"height":844}, is_mobile=True, ignore_https_errors=True)
        page.goto(origin+"/login")
        page.get_by_label("账号").fill(account)
        page.get_by_label("密码", exact=True).fill(PASSWORD)
        page.get_by_role("button", name="登录",exact=True).click()
        page.wait_for_url("**/me")
        page.goto(origin+"/seats")
        expect(page.locator(".time-track").first).to_be_visible()
        page.get_by_role("combobox",name="自习室",exact=True).select_option(str(room))
        page.get_by_role("button",name="清空条件").click()
        expect(page.get_by_role("combobox",name="自习室",exact=True)).to_have_value("0")
        page.get_by_role("combobox",name="自习室",exact=True).select_option(str(room))
        page.get_by_label("日期").fill(tomorrow.isoformat())
        page.get_by_label("开始").fill("16:30")
        page.get_by_label("结束").fill("17:30")
        page.get_by_role("button",name="查询座位").click()
        page.get_by_role("button", name="M01 · 空闲").click()
        page.get_by_role("button", name="确认预约").click()
        expect(page.get_by_role("status")).to_contain_text("预约成功")
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
        page.get_by_text("查看我的预约",exact=True).click()
        rid=sql(f"SELECT MAX(id) FROM reservation WHERE user_id={int(user)} AND status='PENDING'")
        # Move the test reservation into its arrival window instead of making the browser wait overnight.
        sql(f"UPDATE reservation SET start_at=UTC_TIMESTAMP()+INTERVAL 8 HOUR-INTERVAL 1 MINUTE,end_at=UTC_TIMESTAMP()+INTERVAL 9 HOUR,checkin_deadline=UTC_TIMESTAMP()+INTERVAL 8 HOUR+INTERVAL 14 MINUTE WHERE id={int(rid)}")
        code = door_code(login("demo.admin"), room)
        page.locator(f'a[href="/check-in?id={rid}"]').first.click()
        page.get_by_label("现场签到码").fill(code)
        page.get_by_role("button",name="签到",exact=True).click()
        expect(page.get_by_role("status")).to_contain_text("签到成功")
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
        page.get_by_role("button",name="签退",exact=True).click()
        expect(page.get_by_role("status")).to_contain_text("签退成功")
        browser.close()
    print("PASS: mobile 390px login, choose seat, book, open own record, check in and out")


if __name__=="__main__":
    main()
