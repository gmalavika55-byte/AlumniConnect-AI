package com.alumniconnect.auth.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;
import com.alumniconnect.auth.entity.Student;

@Repository
public interface StudentRepository extends JpaRepository<Student, Integer>, JpaSpecificationExecutor<Student> {
    Student findByEmail(String email);
    Student findByRegisterNo(String registerNo);
    Student findByEmailIgnoreCase(String email);
    Student findByRegisterNoIgnoreCase(String registerNo);
}
