"""QA regressions for weekly boundaries, role isolation and risk persistence."""
from datetime import date, timedelta

import pytest
from sqlalchemy import select

from app.models import Attendance, RiskSnapshot
from app.risk_model import trained_model
from test_sprint2 import add_attendance, add_lesson, lesson_payload, login, scenario


@pytest.mark.parametrize("role", ["student", "teacher"])
@pytest.mark.parametrize("path", [
    "/groups/2/journal",
    "/stats/groups/2/weekly-summary",
    "/risk?group_id=2",
])
def test_sprint3_foreign_group_is_forbidden(scenario, role, path):
    client, _ = scenario
    if role == "student":
        response = client.put("/students/1/account", json={
            "login": role, "password": "test-password",
        })
    else:
        response = client.post("/staff", json={
            "login": role, "password": "test-password",
            "full_name": "Teacher", "group_ids": [1],
        })
    assert response.status_code == 201
    client.headers.update(login(client, role))
    assert client.get(path).status_code == 403


def test_weekly_journal_and_summary_exclude_adjacent_weeks(scenario):
    client, _ = scenario
    monday = date.today() - timedelta(days=date.today().weekday())
    for offset in (-1, 0, 6, 7):
        response = client.post("/lessons", json={
            **lesson_payload(), "lesson_date": (monday + timedelta(days=offset)).isoformat(),
        })
        assert response.status_code == 201
        assert add_attendance(client, response.json()["id"], status="absent").status_code == 201

    # A mid-week date must select the same Monday–Sunday interval.
    params = {"week_start": (monday + timedelta(days=3)).isoformat()}
    journal = client.get("/groups/1/journal", params=params)
    assert journal.status_code == 200
    assert journal.json()["week_start"] == monday.isoformat()
    assert [row["lesson_date"] for row in journal.json()["lessons"]] == [
        monday.isoformat(), (monday + timedelta(days=6)).isoformat(),
    ]
    summary = client.get("/stats/groups/1/weekly-summary", params=params)
    assert summary.status_code == 200
    assert summary.json()["total"] == summary.json()["absent"] == 2
    assert summary.json()["attendance_percent"] == 0


def test_failed_batch_keeps_marks_and_saved_prediction_unchanged(scenario):
    client, session = scenario
    lesson_id = add_lesson(client)
    assert add_attendance(client, lesson_id).status_code == 201
    with session() as db:
        original = db.get(RiskSnapshot, 1)
        saved = (original.score, original.calculated_at, original.reasons)

    response = client.post(f"/lessons/{lesson_id}/attendance/batch", json={
        "overrides": [{"student_id": 1, "status": "absent"}],
    })
    assert response.status_code == 409
    with session() as db:
        marks = db.scalars(select(Attendance)).all()
        assert len(marks) == 1 and marks[0].status.value == "present"
        snapshot = db.get(RiskSnapshot, 1)
        assert (snapshot.score, snapshot.calculated_at, snapshot.reasons) == saved
        assert db.get(RiskSnapshot, 2) is None


def test_predictor_failure_mid_group_preserves_both_snapshots(scenario, monkeypatch):
    client, session = scenario
    lesson_id = add_lesson(client)
    assert client.post(f"/lessons/{lesson_id}/attendance/batch", json={}).status_code == 201
    previous = client.get("/risk?group_id=1").json()
    model, metrics = trained_model()

    class FailingPredictor:
        calls = 0

        def predict(self, values):
            self.calls += 1
            if self.calls == 2:
                raise RuntimeError("Predictor interrupted while processing the second student")
            return 0.99

        def explain(self, values):
            return model.explain(values)

    monkeypatch.setattr("app.risk.trained_model", lambda: (FailingPredictor(), metrics))
    response = client.get("/risk?group_id=1")
    assert response.status_code == 200
    assert response.json() == [{**row, "stale": True} for row in previous]
    with session() as db:
        assert [db.get(RiskSnapshot, row["student_id"]).score for row in previous] == [
            row["score"] for row in previous
        ]


@pytest.mark.parametrize("path", [
    "/notifications/absences", "/groups/1/journal",
    "/stats/groups/1/weekly-summary", "/risk?group_id=1",
])
def test_sprint3_routes_require_authentication(scenario, path):
    client, _ = scenario
    client.headers.pop("Authorization")
    assert client.get(path).status_code == 401
