import os
from datetime import date, time, timedelta

from sqlalchemy import select, text

from .db import SessionLocal, engine, initialize_schema
from .models import Attendance, Group, Lesson, Role, StaffGroup, Status, Student, Subject, User
from .security import hash_password


def seed():
    initialize_schema(engine)
    admin_login = os.getenv("ADMIN_LOGIN", "admin")
    with SessionLocal() as db:
        if engine.dialect.name == "postgresql":
            db.execute(text("SELECT pg_advisory_xact_lock(251002)"))
        admin = db.scalar(select(User).where(User.login == admin_login))
        if admin is None:
            admin = User(
                login=admin_login,
                password_hash=hash_password(os.environ["ADMIN_PASSWORD"]),
                full_name="Администратор",
                role=Role.admin,
            )
            db.add(admin)
            db.flush()

        if os.getenv("DEMO_DATA", "false").lower() == "true" and db.scalar(select(Group.id).limit(1)) is None:
            seed_demo(db, admin)
        db.commit()


def seed_demo(db, admin):
    groups = [Group(name="IS-21"), Group(name="IS-22")]
    existing_subjects = {subject.name: subject for subject in db.scalars(select(Subject))}
    subjects = [
        existing_subjects.get(name) or Subject(name=name)
        for name in ("Программирование", "Математика", "Базы данных", "Физика", "Английский язык")
    ]
    db.add_all(groups + subjects)
    db.flush()

    demo_names = [
        ["Иванов Иван", "Петров Пётр", "Сидоров Алексей", "Смирнов Дмитрий",
         "Кузнецов Максим", "Попов Артём", "Васильев Кирилл", "Соколов Михаил"],
        ["Михайлов Андрей", "Новиков Егор", "Фёдоров Никита", "Морозов Даниил",
         "Волков Роман", "Алексеев Тимур", "Лебедев Матвей"],
    ]
    rosters = [
        [Student(full_name=name, group_id=group.id) for name in names]
        for group, names in zip(groups, demo_names)
    ]
    demo_teacher = demo_account(db, "demo-teacher", "Демо преподаватель", Role.teacher, "DEMO_TEACHER_PASSWORD")
    if demo_teacher:
        db.add(StaffGroup(user_id=demo_teacher.id, group_id=groups[0].id))
    demo_student = demo_account(db, "demo-student", demo_names[0][0], Role.student, "DEMO_STUDENT_PASSWORD")
    if demo_student:
        rosters[0][0].user_id = demo_student.id
    for roster in rosters:
        db.add_all(roster)
    db.flush()

    today = date.today()
    # Seed recent pairs by relative date so a fresh database is ready for the demo on any day.
    for group, roster in zip(groups, rosters):
        lessons = [
            Lesson(
                group_id=group.id, subject_id=subjects[index % len(subjects)].id,
                lesson_date=today - timedelta(days=2 * (24 - index)), pair_number=1,
                start_time=time(9), end_time=time(10, 30),
            )
            for index in range(24)
        ]
        db.add_all(lessons)
        db.flush()
        statuses = [Status.present, Status.present, Status.present, Status.absent, Status.late]
        at_risk_pattern = [Status.present, Status.absent, Status.present, Status.absent, Status.absent]
        for lesson_index, lesson in enumerate(lessons):
            for student_index, student in enumerate(roster):
                status = (
                    at_risk_pattern[(lesson_index + 1) % len(at_risk_pattern)]
                    if student is rosters[0][0] else statuses[(lesson_index + student_index) % len(statuses)]
                )
                db.add(Attendance(lesson_id=lesson.id, student_id=student.id, status=status, marked_by=admin.id))

        db.add(Lesson(
            group_id=group.id, subject_id=subjects[0].id, lesson_date=today,
            pair_number=2, start_time=time(10, 45), end_time=time(12, 15),
        ))


def demo_account(db, login, name, role, password_variable):
    password = os.getenv(password_variable)
    if not password or db.scalar(select(User.id).where(User.login == login)) is not None:
        return None
    user = User(login=login, full_name=name, role=role, password_hash=hash_password(password))
    db.add(user)
    db.flush()
    return user


if __name__ == "__main__":
    seed()
