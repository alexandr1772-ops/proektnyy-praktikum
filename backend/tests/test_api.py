from fastapi.testclient import TestClient

from app.main import app


def test_health_and_seeded_database():
    with TestClient(app) as client:
        assert client.get("/health").json() == {"status": "ok"}

        response = client.get("/health/db")
        assert response.status_code == 200
        data = response.json()
        assert data["database"] == "connected"
        assert data["users"] >= 1
        assert data["groups"] == 2
        assert data["students"] == 15
        assert data["subjects"] == 5
        assert data["lessons"] > 0
        assert data["attendance"] > 0


def test_login_and_demo_endpoints():
    with TestClient(app) as client:
        login = client.post(
            "/auth/login",
            json={"login": "admin", "password": "test-password"},
        )
        assert login.status_code == 200
        assert login.json()["role"] == "admin"

        client.headers["Authorization"] = "Bearer " + login.json()["access_token"]

        groups = client.get("/groups")
        assert groups.status_code == 200
        assert len(groups.json()) == 2

        lessons = client.get("/lessons")
        assert lessons.status_code == 200
        assert len(lessons.json()) > 0


def test_seeded_demo_roles_and_unmarked_pair():
    with TestClient(app) as client:
        teacher = client.post("/auth/login", json={"login": "demo-teacher", "password": "test-teacher-password"})
        assert teacher.json()["role"] == "teacher"
        client.headers["Authorization"] = "Bearer " + teacher.json()["access_token"]
        group, = client.get("/groups").json()
        assert group["name"] == "IS-21"
        journal = client.get(f"/groups/{group['id']}/journal").json()
        assert any(lesson["pair_number"] == 2 and not lesson["attendance"] for lesson in journal["lessons"])
        risks = client.get(f"/risk?group_id={group['id']}").json()
        assert any(row["full_name"] == "Иванов Иван" for row in risks)

        student = client.post("/auth/login", json={"login": "demo-student", "password": "test-student-password"})
        assert student.json()["role"] == "student"
        client.headers["Authorization"] = "Bearer " + student.json()["access_token"]
        student_profile, = client.get("/students").json()
        assert student_profile["full_name"] == "Иванов Иван"
