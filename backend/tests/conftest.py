import os

os.environ.update(
    DATABASE_URL="sqlite:///:memory:",
    ADMIN_LOGIN="admin",
    ADMIN_PASSWORD="test-password",
    DEMO_DATA="true",
    DEMO_TEACHER_PASSWORD="test-teacher-password",
    DEMO_STUDENT_PASSWORD="test-student-password",
)
