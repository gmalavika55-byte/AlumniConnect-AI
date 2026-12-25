package com.alumniconnect.auth.entity;

/**
 * Minimal read-only projection of a Student profile for authorized alumni/admin directory search.
 * Excludes sensitive fields such as password, email, mobile, registerNo, CGPA, and resumeUrl.
 */
public class StudentDirectoryDTO {

    private Integer studentId;
    private String name;
    private String department;
    private String course;
    private Integer yearOfStudy;
    private String batch;
    private String skills;
    private String careerGoal;

    public StudentDirectoryDTO() {
    }

    public StudentDirectoryDTO(Student student) {
        if (student != null) {
            this.studentId = student.getStudentId();
            this.name = student.getName();
            this.department = student.getDepartment();
            this.course = student.getCourse();
            this.yearOfStudy = student.getYearOfStudy();
            this.batch = student.getBatch();
            this.skills = student.getSkills();
            this.careerGoal = student.getCareerGoal();
        }
    }

    public Integer getStudentId() {
        return studentId;
    }

    public void setStudentId(Integer studentId) {
        this.studentId = studentId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDepartment() {
        return department;
    }

    public void setDepartment(String department) {
        this.department = department;
    }

    public String getCourse() {
        return course;
    }

    public void setCourse(String course) {
        this.course = course;
    }

    public Integer getYearOfStudy() {
        return yearOfStudy;
    }

    public void setYearOfStudy(Integer yearOfStudy) {
        this.yearOfStudy = yearOfStudy;
    }

    public String getBatch() {
        return batch;
    }

    public void setBatch(String batch) {
        this.batch = batch;
    }

    public String getSkills() {
        return skills;
    }

    public void setSkills(String skills) {
        this.skills = skills;
    }

    public String getCareerGoal() {
        return careerGoal;
    }

    public void setCareerGoal(String careerGoal) {
        this.careerGoal = careerGoal;
    }
}
