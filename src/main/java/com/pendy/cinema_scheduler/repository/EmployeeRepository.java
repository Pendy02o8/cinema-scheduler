package com.pendy.cinema_scheduler.repository;

import com.pendy.cinema_scheduler.entity.Employee;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {
    List<Employee> findAllByNameAndIsActiveTrue(String name);
    boolean existsByNameAndIsActiveTrue(String name);
    boolean existsByNameAndIsActiveTrueAndIdNot(String name, Long id);
    List<Employee> findByEmployeeTypeIn(List<String> employeeTypes);
    List<Employee> findAllByOrderBySortOrderAscIdAsc();
    List<Employee> findByIsActiveTrueOrderBySortOrderAscIdAsc();
    List<Employee> findByRequiresMonthlyLeaveTrueOrderBySortOrderAscIdAsc();
}
