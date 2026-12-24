#!/usr/bin/env python3
"""Create an isolated set of records for manual client acceptance."""
import argparse
import getpass
import json
import secrets
from datetime import datetime, timedelta
from urllib.request import Request, urlopen
from zoneinfo import ZoneInfo


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("server", help="Base address of a test backend")
    parser.add_argument("--admin", default="admin")
    parser.add_argument("--zone", default="UTC")
    args = parser.parse_args()
    base = args.server.rstrip("/")
    zone = ZoneInfo(args.zone)
    password = getpass.getpass("Пароль администратора тестового стенда: ")

    def call(path, *, method="GET", token=None, data=None):
        headers = {"Accept": "application/json"}
        if token:
            headers["Authorization"] = f"Bearer {token}"
        body = None if data is None else json.dumps(data).encode()
        if body is not None:
            headers["Content-Type"] = "application/json"
        with urlopen(Request(base + path, data=body, headers=headers, method=method), timeout=20) as response:
            payload = response.read()
            return json.loads(payload) if payload else None

    def login(username, password):
        return call("/api/session/login", method="POST", data={"username": username, "password": password})["accessToken"]

    admin = login(args.admin, password)
    tag = secrets.token_hex(3)
    credentials = []
    employees = []
    for key, name, manage in (("organizer", "Анна Волкова", True), ("worker", "Илья Соколов", False)):
        employee = call("/api/employees", method="POST", token=admin, data={"name": name})["id"]
        username = f"{key}-{tag}"
        secret = secrets.token_urlsafe(12)
        call("/api/accounts", method="POST", token=admin, data={
            "username": username, "password": secret,
            "access": {"employeeId": employee, "manageOrders": manage, "plan": manage},
        })
        worker_token = login(username, secret)
        credentials.append((username, secret))
        employees.append((employee, worker_token))

    now = datetime.now(zone)
    today = now.date()
    tomorrow = today + timedelta(days=1)
    report_day = today - timedelta(days=1)
    deadline = (today + timedelta(days=10)).isoformat()

    for employee, token in employees:
        for date in (report_day, today, tomorrow):
            call(f"/api/employees/{employee}/availability", method="POST", token=token,
                 data={"date": date.isoformat(), "startTime": "07:00", "endTime": "22:00"})

    organizer, organizer_token = employees[0]
    worker, worker_token = employees[1]

    def order(model):
        return call("/api/orders", method="POST", token=organizer_token, data={
            "source": "Учебный стенд", "boatModel": model,
            "configuration": "Алюминиевый корпус, раздельные консоли.", "deadline": deadline,
        })["id"]

    def work(order_id, title):
        return call(f"/api/orders/{order_id}/works", method="POST", token=organizer_token, data={
            "stage": "Корпус", "title": title, "minParticipants": 2,
        })["id"]

    def session(work_id, date, start, end, agreed):
        item = call(f"/api/works/{work_id}/executions", method="POST", token=organizer_token, data={
            "creatorId": organizer, "date": date.isoformat(), "startTime": start, "endTime": end,
            "participantIds": [organizer, worker],
        })["execution"]["id"]
        if agreed:
            call(f"/api/executions/{item}/responses", method="POST", token=worker_token,
                 data={"employeeId": worker, "accepted": True})
        return item

    first = order("Лодка М-5")
    sanding = work(first, "Шлифовка корпуса")
    deck = work(first, "Сборка палубы")
    session(sanding, today, "10:00", "12:00", True)
    session(deck, today, "13:30", "15:00", False)
    session(sanding, tomorrow, "10:00", "12:00", True)
    session(sanding, report_day, "08:00", "09:00", True)

    ready = order("Лодка М-6")
    inspected = work(ready, "Итоговая проверка корпуса")
    finished = session(inspected, report_day, "11:00", "12:00", True)
    call(f"/api/executions/{finished}/result", method="POST", token=worker_token,
         data={"employeeId": worker, "result": "COMPLETED"})

    for username, secret in credentials:
        print(f"{username}  {secret}")
    print(f"Заказы: №{first} (план), №{ready} (готов к передаче). Дата отчёта: {report_day}.")


if __name__ == "__main__":
    main()
