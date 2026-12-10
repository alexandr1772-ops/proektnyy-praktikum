import logging
from collections import defaultdict
from datetime import UTC, date, timedelta

from sqlalchemy import select
from sqlalchemy.orm import Session

from .access import utc_now
from .models import Attendance, Lesson, RiskSnapshot, Status, Student
from .risk_model import features, trained_model
from .schemas import RiskOut

logger = logging.getLogger(__name__)


def calculate_risks(db: Session, group_id: int, student_ids: list[int]) -> dict[int, tuple[RiskSnapshot, bool]]:
    """Refresh snapshots while the caller holds locks on the affected students."""
    if not student_ids:
        return {}

    snapshots = {
        row.student_id: row for row in db.scalars(
            select(RiskSnapshot).where(RiskSnapshot.student_id.in_(student_ids))
        )
    }
    today = date.today()
    histories = defaultdict(list)
    for student_id, status in db.execute(
        select(Attendance.student_id, Attendance.status)
        .join(Lesson, Lesson.id == Attendance.lesson_id)
        .where(
            Lesson.group_id == group_id,
            Lesson.lesson_date.between(today - timedelta(weeks=8), today),
            Attendance.student_id.in_(student_ids),
        )
        .order_by(Lesson.lesson_date, Lesson.pair_number, Lesson.id)
    ):
        histories[student_id].append(status)

    if not histories:
        return {}

    values_by_student = {student_id: features(history) for student_id, history in histories.items()}
    # Keep errors from the predictor separate from database errors and writes.
    try:
        model, _ = trained_model()
        predictions = {
            student_id: (model.predict(values), model.explain(values))
            for student_id, values in values_by_student.items()
        }
    except Exception:
        logger.exception("Could not calculate attendance risk")
        return {student_id: (snapshot, True) for student_id, snapshot in snapshots.items() if student_id in histories}

    calculated_at = utc_now()
    results = {}
    for student_id, (probability, reasons) in predictions.items():
        snapshot = snapshots.get(student_id)
        if snapshot is None:
            snapshot = RiskSnapshot(student_id=student_id)
            db.add(snapshot)
        snapshot.score = round(probability, 4)
        snapshot.risk_level = "high" if snapshot.score >= 0.5 else "medium" if snapshot.score >= 0.3 else "low"
        snapshot.attendance_percent = round(values_by_student[student_id][0] * 100, 2)
        snapshot.absences = histories[student_id].count(Status.absent)
        snapshot.reasons = reasons
        snapshot.calculated_at = calculated_at
        results[student_id] = (snapshot, False)
    return results


def risk_response(student: Student, snapshot: RiskSnapshot, stale: bool) -> RiskOut:
    return RiskOut(
        student_id=student.id,
        full_name=student.full_name,
        attendance_percent=snapshot.attendance_percent,
        absences=snapshot.absences,
        risk_level=snapshot.risk_level,
        risk_probability=snapshot.score,
        score=snapshot.score,
        reasons=snapshot.reasons,
        calculated_at=snapshot.calculated_at.replace(tzinfo=UTC),
        stale=stale,
    )
