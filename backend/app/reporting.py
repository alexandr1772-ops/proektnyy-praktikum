from collections import defaultdict
from datetime import date, timedelta
from typing import Annotated

from fastapi import APIRouter, HTTPException, Query
from sqlalchemy import func, select

from .access import Actor, DB, check_group, check_student, scope_groups
from .db import begin_sqlite_write
from .models import Attendance, Group, Lesson, Role, Status, Student, Subject
from .registry import find, students_query
from .risk import calculate_risks, risk_response
from .schemas import (
    CountsOut, JournalLessonOut, JournalOut, LessonOut, RiskLevel, RiskOut, StatsOut, WeeklySummaryOut,
)

router = APIRouter()
Weeks = Annotated[int, Query(ge=1, le=52)]


def records_query(start, end):
    return (
        select(Attendance.student_id, Attendance.status, func.count())
        .join(Lesson, Lesson.id == Attendance.lesson_id)
        .where(Lesson.lesson_date.between(start, end))
        .group_by(Attendance.student_id, Attendance.status)
    )


def recent_records(weeks):
    today = date.today()
    return records_query(today - timedelta(weeks=weeks), today)


def week_bounds(day):
    day = day or date.today()
    start = day - timedelta(days=day.weekday())
    return start, start + timedelta(days=min(6, (date.max - start).days))


def counts(status_counts):
    total = sum(status_counts.values())
    percent = (status_counts.get(Status.present, 0) + status_counts.get(Status.late, 0)) / total if total else 0
    return {
        "total": total,
        **{status.value: status_counts.get(status, 0) for status in Status},
        "attendance_percent": round(percent * 100, 2),
    }


def by_student(db, query):
    result = defaultdict(dict)
    for student_id, status, total in db.execute(query):
        result[student_id][status] = total
    return result


@router.get("/stats", response_model=list[StatsOut])
def group_student_stats(group_id: int, db: DB, actor: Actor, weeks: Weeks = 8):
    check_group(db, actor, group_id)
    find(db, Group, group_id)
    students = db.scalars(students_query(actor, group_id)).all()
    grouped = by_student(db, recent_records(weeks).where(
        Lesson.group_id == group_id,
        Attendance.student_id.in_([student.id for student in students]),
    ))
    return [StatsOut(student_id=student.id, full_name=student.full_name, **counts(grouped[student.id]))
            for student in students]


@router.get("/stats/students/{student_id}", response_model=StatsOut)
def student_stats(student_id: int, db: DB, actor: Actor, weeks: Weeks = 8):
    student = find(db, Student, student_id)
    check_student(db, actor, student)
    grouped = by_student(db, recent_records(weeks).where(Attendance.student_id == student_id))
    return StatsOut(student_id=student.id, full_name=student.full_name, **counts(grouped[student.id]))


def aggregate(db, query):
    totals = defaultdict(int)
    for _, status, total in db.execute(query):
        totals[status] += total
    return CountsOut(**counts(totals))


@router.get("/stats/groups/{group_id}", response_model=CountsOut)
def group_stats(group_id: int, db: DB, actor: Actor, weeks: Weeks = 8):
    check_group(db, actor, group_id, write=True)
    find(db, Group, group_id)
    return aggregate(db, recent_records(weeks).where(Lesson.group_id == group_id))


@router.get("/stats/subjects/{subject_id}", response_model=CountsOut)
def subject_stats(subject_id: int, db: DB, actor: Actor, weeks: Weeks = 8, group_id: int | None = None):
    if actor.role == Role.student:
        raise HTTPException(403, "Общая статистика доступна преподавателю или администратору")
    find(db, Subject, subject_id)
    query = scope_groups(recent_records(weeks), Lesson.group_id, actor).where(Lesson.subject_id == subject_id)
    if group_id is not None:
        check_group(db, actor, group_id)
        find(db, Group, group_id)
        query = query.where(Lesson.group_id == group_id)
    return aggregate(db, query)


@router.get("/groups/{group_id}/journal", response_model=JournalOut)
def weekly_journal(group_id: int, db: DB, actor: Actor, week_start: date | None = None):
    check_group(db, actor, group_id)
    find(db, Group, group_id)
    start, end = week_bounds(week_start)
    students = db.scalars(students_query(actor, group_id)).all()
    lessons = db.scalars(select(Lesson).where(
        Lesson.group_id == group_id, Lesson.lesson_date.between(start, end),
    ).order_by(Lesson.lesson_date, Lesson.pair_number, Lesson.id)).all()
    rows = db.scalars(select(Attendance).where(
        Attendance.lesson_id.in_([lesson.id for lesson in lessons]),
        Attendance.student_id.in_([student.id for student in students]),
    ).order_by(Attendance.student_id))
    by_lesson = defaultdict(list)
    for row in rows:
        by_lesson[row.lesson_id].append(row)
    return {
        "week_start": start,
        "students": students,
        "lessons": [
            JournalLessonOut(
                **LessonOut.model_validate(lesson, from_attributes=True).model_dump(),
                attendance=by_lesson[lesson.id],
            )
            for lesson in lessons
        ],
    }


@router.get("/stats/groups/{group_id}/weekly-summary", response_model=WeeklySummaryOut)
def weekly_summary(group_id: int, db: DB, actor: Actor, week_start: date | None = None):
    check_group(db, actor, group_id, write=True)
    group = find(db, Group, group_id)
    start, end = week_bounds(week_start)
    totals = aggregate(db, records_query(start, end).where(Lesson.group_id == group_id))
    summary = (
        f"Группа {group.name}. Посещаемость: {totals.attendance_percent:g}%. "
        f"Пропусков: {totals.absent}, опозданий: {totals.late}. Всего отметок: {totals.total}."
        if totals.total else f"Группа {group.name}. За неделю отметок нет."
    )
    return WeeklySummaryOut(week_start=start, summary=summary, **totals.model_dump())


@router.get("/risk", response_model=list[RiskOut])
def risk(group_id: int, db: DB, actor: Actor, student_id: int | None = None, risk_level: RiskLevel | None = None):
    check_group(db, actor, group_id)
    find(db, Group, group_id)
    students = students_query(actor, group_id)
    if student_id is not None:
        student = find(db, Student, student_id)
        check_student(db, actor, student)
        if student.group_id != group_id:
            raise HTTPException(404, "Студент не состоит в группе")
        students = students.where(Student.id == student_id)
    begin_sqlite_write(db)
    roster = db.scalars(students.order_by(None).order_by(Student.id).with_for_update()).all()
    calculated = calculate_risks(db, group_id, [student.id for student in roster])
    db.commit()
    results = []
    for student in sorted(roster, key=lambda row: (row.full_name, row.id)):
        if student.id in calculated:
            snapshot, stale = calculated[student.id]
            if risk_level is None or snapshot.risk_level == risk_level:
                results.append(risk_response(student, snapshot, stale))
    return results
