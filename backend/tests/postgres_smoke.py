import json
from pathlib import Path
from urllib.request import Request, urlopen


def request(path, *, token=None, data=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    body = json.dumps(data).encode() if data is not None else None
    with urlopen(Request(f"http://127.0.0.1:8000{path}", data=body, headers=headers), timeout=5) as response:
        return json.load(response)


def main():
    demo_env = dict(
        line.split("=", 1) for line in Path(".env.example").read_text(encoding="utf-8").splitlines()
        if line and not line.startswith("#")
    )
    health = request("/health/db")
    assert health["database"] == "connected" and health["attendance"] > 0

    teacher = request("/auth/login", data={"login": "demo-teacher", "password": demo_env["DEMO_TEACHER_PASSWORD"]})
    teacher_token = teacher["access_token"]
    group, = request("/groups", token=teacher_token)
    journal = request(f"/groups/{group['id']}/journal", token=teacher_token)
    lesson, = (row for row in journal["lessons"] if row["pair_number"] == 2 and not row["attendance"])
    student_id = next(row["id"] for row in journal["students"] if row["full_name"] == "Иванов Иван")

    risk_path = f"/risk?group_id={group['id']}&student_id={student_id}"
    before, = request(risk_path, token=teacher_token)
    assert before["risk_level"] == "medium"
    request(f"/lessons/{lesson['id']}/attendance/batch", token=teacher_token, data={
        "overrides": [{"student_id": student_id, "status": "absent"}],
    })
    risk, = request(f"{risk_path}&risk_level=high", token=teacher_token)
    assert risk["score"] > before["score"] and risk["reasons"] and not risk["stale"]

    student = request("/auth/login", data={"login": "demo-student", "password": demo_env["DEMO_STUDENT_PASSWORD"]})
    notifications = request("/notifications/absences", token=student["access_token"])
    assert notifications[0]["lesson_id"] == lesson["id"]
    print("API and seeded database are ready")


if __name__ == "__main__":
    main()
