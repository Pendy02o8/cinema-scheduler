package com.pendy.cinema_scheduler.service;

import com.pendy.cinema_scheduler.entity.Employee;
import com.pendy.cinema_scheduler.entity.WeeklySchedule;
import com.pendy.cinema_scheduler.exception.DataValidationException;
import com.pendy.cinema_scheduler.repository.AvailabilityRepository;
import com.pendy.cinema_scheduler.repository.EmployeeRepository;
import com.pendy.cinema_scheduler.repository.WeeklyScheduleRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AvailabilityServiceTest {

    private static final Long WEEKLY_SCHEDULE_ID = 9L;

    @Mock
    private AvailabilityRepository availabilityRepository;

    @Mock
    private EmployeeRepository employeeRepository;

    @Mock
    private WeeklyScheduleRepository weeklyScheduleRepository;

    @InjectMocks
    private AvailabilityService availabilityService;

    @Test
    void importFromExcelUsesSingleActiveEmployee() throws IOException {
        Employee employee = employee(1L, "王小明", true);
        stubWeeklySchedule();
        when(employeeRepository.findAllByNameAndIsActiveTrue("王小明"))
                .thenReturn(List.of(employee));

        int count = availabilityService.importFromExcel(excelWithEmployee("王小明"), WEEKLY_SCHEDULE_ID);

        assertEquals(1, count);
        verify(availabilityRepository).flush();
        verify(availabilityRepository).saveAllAndFlush(argThat(availabilities ->
                toList(availabilities).size() == 1
                        && toList(availabilities).get(0).getEmployee() == employee
                        && "ALL_DAY".equals(toList(availabilities).get(0).getAvailabilityType())
        ));
    }

    @Test
    void importFromExcelIgnoresInactiveDuplicateWhenSingleActiveEmployeeExists() throws IOException {
        Employee activeEmployee = employee(2L, "王小明", true);
        stubWeeklySchedule();
        when(employeeRepository.findAllByNameAndIsActiveTrue("王小明"))
                .thenReturn(List.of(activeEmployee));

        int count = availabilityService.importFromExcel(excelWithEmployee("王小明"), WEEKLY_SCHEDULE_ID);

        assertEquals(1, count);
        verify(availabilityRepository).saveAllAndFlush(argThat(availabilities ->
                toList(availabilities).size() == 1
                        && toList(availabilities).get(0).getEmployee().getId().equals(2L)
        ));
    }

    @Test
    void importFromExcelSkipsMissingEmployee() throws IOException {
        stubWeeklySchedule();
        when(employeeRepository.findAllByNameAndIsActiveTrue("王小明"))
                .thenReturn(Collections.emptyList());

        int count = availabilityService.importFromExcel(excelWithEmployee("王小明"), WEEKLY_SCHEDULE_ID);

        assertEquals(0, count);
        verify(availabilityRepository).saveAllAndFlush(argThat(availabilities -> toList(availabilities).isEmpty()));
    }

    @Test
    void importFromExcelFailsBeforeSaveWhenDuplicateActiveEmployeesExist() throws IOException {
        stubWeeklySchedule();
        when(employeeRepository.findAllByNameAndIsActiveTrue("王小明"))
                .thenReturn(List.of(
                        employee(1L, "王小明", true),
                        employee(2L, "王小明", true)
                ));

        DataValidationException exception = assertThrows(
                DataValidationException.class,
                () -> availabilityService.importFromExcel(excelWithEmployee("王小明"), WEEKLY_SCHEDULE_ID)
        );

        assertEquals("存在多筆同名的在職員工：王小明，請先至員工管理確認資料", exception.getMessage());
        verify(availabilityRepository).deleteByWeeklySchedule_Id(WEEKLY_SCHEDULE_ID);
        verify(availabilityRepository, never()).saveAllAndFlush(anyList());
    }

    @Test
    void importFromExcelFailsWhenSameEmployeeAppearsInMultipleRows() throws IOException {
        stubWeeklySchedule();
        when(employeeRepository.findAllByNameAndIsActiveTrue("王小明"))
                .thenReturn(List.of(employee(1L, "王小明", true)));

        DataValidationException exception = assertThrows(
                DataValidationException.class,
                () -> availabilityService.importFromExcel(
                        excelWithRows(List.of(
                                rowData("王小明", "整天可"),
                                rowData("王小明", "休")
                        )),
                        WEEKLY_SCHEDULE_ID
                )
        );

        assertTrue(exception.getMessage().contains("Excel 中員工「王小明」出現多次"));
        verify(availabilityRepository, never()).saveAllAndFlush(anyList());
    }

    @Test
    void importFromExcelReportsRowEmployeeDateAndContentForInvalidAvailabilityText() throws IOException {
        stubWeeklySchedule();
        when(employeeRepository.findAllByNameAndIsActiveTrue("王小明"))
                .thenReturn(List.of(employee(1L, "王小明", true)));

        DataValidationException exception = assertThrows(
                DataValidationException.class,
                () -> availabilityService.importFromExcel(excelWithEmployeeAndValue("王小明", "09:00"), WEEKLY_SCHEDULE_ID)
        );

        assertTrue(exception.getMessage().contains("第 2 列、員工 王小明、日期 2026-06-15、內容「09:00」格式錯誤"));
        verify(availabilityRepository, never()).saveAllAndFlush(anyList());
    }

    @Test
    void importFromExcelTrimsImportedEmployeeName() throws IOException {
        Employee employee = employee(1L, "王小明", true);
        stubWeeklySchedule();
        when(employeeRepository.findAllByNameAndIsActiveTrue("王小明"))
                .thenReturn(List.of(employee));

        int count = availabilityService.importFromExcel(excelWithEmployee("　王小明 "), WEEKLY_SCHEDULE_ID);

        assertEquals(1, count);
        verify(availabilityRepository).saveAllAndFlush(argThat(availabilities ->
                toList(availabilities).size() == 1
                        && toList(availabilities).get(0).getEmployee() == employee
        ));
    }

    @Test
    void importFromExcelReportsNumericCellAsInvalidWhenItDoesNotMatchSupportedTextFormat() throws IOException {
        stubWeeklySchedule();
        when(employeeRepository.findAllByNameAndIsActiveTrue("王小明"))
                .thenReturn(List.of(employee(1L, "王小明", true)));

        DataValidationException exception = assertThrows(
                DataValidationException.class,
                () -> availabilityService.importFromExcel(excelWithEmployeeAndValue("王小明", 900), WEEKLY_SCHEDULE_ID)
        );

        assertTrue(exception.getMessage().contains("第 2 列、員工 王小明、日期 2026-06-15、內容「900」格式錯誤"));
        verify(availabilityRepository, never()).saveAllAndFlush(anyList());
    }

    private void stubWeeklySchedule() {
        WeeklySchedule weeklySchedule = new WeeklySchedule();
        weeklySchedule.setId(WEEKLY_SCHEDULE_ID);
        weeklySchedule.setWeekStartDate(LocalDate.of(2026, 6, 15));
        weeklySchedule.setWeekEndDate(LocalDate.of(2026, 6, 21));
        when(weeklyScheduleRepository.findById(WEEKLY_SCHEDULE_ID))
                .thenReturn(Optional.of(weeklySchedule));
    }

    private MockMultipartFile excelWithEmployee(String employeeName) throws IOException {
        return excelWithEmployeeAndValue(employeeName, "整天可");
    }

    private MockMultipartFile excelWithEmployeeAndValue(String employeeName, Object value) throws IOException {
        return excelWithRows(List.of(rowData(employeeName, value)));
    }

    private MockMultipartFile excelWithRows(List<RowData> rows) throws IOException {
        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("availability");
            sheet.createRow(0);

            for (int index = 0; index < rows.size(); index++) {
                RowData rowData = rows.get(index);
                Row row = sheet.createRow(index + 1);
                row.createCell(1).setCellValue(rowData.employeeName());
                if (rowData.value() instanceof Integer numericValue) {
                    row.createCell(2).setCellValue(numericValue);
                } else {
                    row.createCell(2).setCellValue(String.valueOf(rowData.value()));
                }
            }

            workbook.write(outputStream);
            return new MockMultipartFile(
                    "file",
                    "availability.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    outputStream.toByteArray()
            );
        }
    }

    private Employee employee(Long id, String name, Boolean isActive) {
        Employee employee = new Employee();
        employee.setId(id);
        employee.setName(name);
        employee.setIsActive(isActive);
        return employee;
    }

    private RowData rowData(String employeeName, Object value) {
        return new RowData(employeeName, value);
    }

    private List<com.pendy.cinema_scheduler.entity.Availability> toList(
            Iterable<com.pendy.cinema_scheduler.entity.Availability> availabilities
    ) {
        return StreamSupport.stream(availabilities.spliterator(), false).toList();
    }

    private record RowData(String employeeName, Object value) {
    }
}
