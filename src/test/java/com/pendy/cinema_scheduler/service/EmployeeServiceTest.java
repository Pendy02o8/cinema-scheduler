package com.pendy.cinema_scheduler.service;

import com.pendy.cinema_scheduler.dto.EmployeeRequest;
import com.pendy.cinema_scheduler.entity.Employee;
import com.pendy.cinema_scheduler.exception.DataValidationException;
import com.pendy.cinema_scheduler.repository.AvailabilityRepository;
import com.pendy.cinema_scheduler.repository.EmployeeRepository;
import com.pendy.cinema_scheduler.repository.MonthlyLeaveRepository;
import com.pendy.cinema_scheduler.repository.ScheduleAssignmentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmployeeServiceTest {

    @Mock
    private EmployeeRepository employeeRepository;

    @Mock
    private ScheduleAssignmentRepository scheduleAssignmentRepository;

    @Mock
    private MonthlyLeaveRepository monthlyLeaveRepository;

    @Mock
    private AvailabilityRepository availabilityRepository;

    @InjectMocks
    private EmployeeService employeeService;

    @Test
    void createEmployeeRejectsDuplicateActiveEmployeeName() {
        EmployeeRequest request = employeeRequest(" 王小明 ", true);
        when(employeeRepository.existsByNameAndIsActiveTrue("王小明")).thenReturn(true);

        DataValidationException exception = assertThrows(
                DataValidationException.class,
                () -> employeeService.createEmployee(request)
        );

        assertEquals("已有同名的在職員工：王小明", exception.getMessage());
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    @Test
    void createEmployeeAllowsNameWhenOnlyInactiveEmployeeExists() {
        EmployeeRequest request = employeeRequest(" 王小明 ", true);
        when(employeeRepository.existsByNameAndIsActiveTrue("王小明")).thenReturn(false);
        when(employeeRepository.save(any(Employee.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Employee employee = employeeService.createEmployee(request);

        assertEquals("王小明", employee.getName());
        verify(employeeRepository).save(argThat(saved ->
                "王小明".equals(saved.getName()) && Boolean.TRUE.equals(saved.getIsActive())
        ));
    }

    @Test
    void updateEmployeeRejectsRenameOrReactivationToDuplicateActiveName() {
        Employee existing = employee(2L, "小華", false);
        EmployeeRequest request = employeeRequest(" 王小明 ", true);
        when(employeeRepository.findById(2L)).thenReturn(Optional.of(existing));
        when(employeeRepository.existsByNameAndIsActiveTrueAndIdNot("王小明", 2L)).thenReturn(true);

        DataValidationException exception = assertThrows(
                DataValidationException.class,
                () -> employeeService.updateEmployee(2L, request)
        );

        assertEquals("已有同名的在職員工：王小明", exception.getMessage());
        verify(employeeRepository, never()).save(any(Employee.class));
    }

    @Test
    void updateEmployeeExcludesItselfWhenCheckingDuplicateActiveName() {
        Employee existing = employee(2L, "王小明", true);
        EmployeeRequest request = employeeRequest(" 王小明 ", true);
        when(employeeRepository.findById(2L)).thenReturn(Optional.of(existing));
        when(employeeRepository.existsByNameAndIsActiveTrueAndIdNot("王小明", 2L)).thenReturn(false);
        when(employeeRepository.save(any(Employee.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Employee employee = employeeService.updateEmployee(2L, request);

        assertEquals("王小明", employee.getName());
        verify(employeeRepository).save(existing);
    }

    private EmployeeRequest employeeRequest(String name, Boolean isActive) {
        EmployeeRequest request = new EmployeeRequest();
        request.setName(name);
        request.setIsActive(isActive);
        return request;
    }

    private Employee employee(Long id, String name, Boolean isActive) {
        Employee employee = new Employee();
        employee.setId(id);
        employee.setName(name);
        employee.setIsActive(isActive);
        return employee;
    }
}
