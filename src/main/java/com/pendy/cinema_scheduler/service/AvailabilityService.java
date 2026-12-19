package com.pendy.cinema_scheduler.service;

import com.pendy.cinema_scheduler.dto.AvailabilityRequest;
import com.pendy.cinema_scheduler.entity.Availability;
import com.pendy.cinema_scheduler.exception.DataValidationException;
import com.pendy.cinema_scheduler.repository.AvailabilityRepository;
import com.pendy.cinema_scheduler.repository.EmployeeRepository;
import com.pendy.cinema_scheduler.repository.WeeklyScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.springframework.stereotype.Service;

import com.pendy.cinema_scheduler.entity.Employee;
import com.pendy.cinema_scheduler.entity.WeeklySchedule;

import org.apache.poi.ss.usermodel.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


@Service
@RequiredArgsConstructor
public class AvailabilityService {

    private final AvailabilityRepository availabilityRepository;
    private final EmployeeRepository employeeRepository;
    private final WeeklyScheduleRepository weeklyScheduleRepository;

    public List<Availability> getAllAvailability() {
        return availabilityRepository.findAll();
    }

    public Availability getAvailabilityById(Long id){
        return availabilityRepository.findById(id).orElseThrow(()->new RuntimeException("未提供假表"));
    }

    public Availability createAvailability(AvailabilityRequest request) {
        Employee employee = employeeRepository.findById(request.getEmployeeId())
                .orElseThrow(() -> new RuntimeException("Employee not found"));

        WeeklySchedule weeklySchedule = weeklyScheduleRepository.findById(request.getWeeklyScheduleId())
                .orElseThrow(() -> new RuntimeException("WeeklySchedule not found"));

        Availability availability = new Availability();
        availability.setEmployee(employee);
        availability.setWeeklySchedule(weeklySchedule);
        availability.setDate(request.getDate());
        availability.setAvailabilityType(request.getAvailabilityType());
        availability.setBoundaryTime(request.getBoundaryTime());
        availability.setNote(request.getNote());

        return availabilityRepository.save(availability);
    }

    public Availability updateAvailability(Long id, AvailabilityRequest request) {
        Availability availability = getAvailabilityById(id);

        Employee employee = employeeRepository.findById(request.getEmployeeId())
                .orElseThrow(() -> new RuntimeException("Employee not found"));

        WeeklySchedule weeklySchedule = weeklyScheduleRepository.findById(request.getWeeklyScheduleId())
                .orElseThrow(() -> new RuntimeException("WeeklySchedule not found"));

        availability.setEmployee(employee);
        availability.setWeeklySchedule(weeklySchedule);
        availability.setDate(request.getDate());
        availability.setAvailabilityType(request.getAvailabilityType());
        availability.setBoundaryTime(request.getBoundaryTime());
        availability.setNote(request.getNote());

        return availabilityRepository.save(availability);
    }

    public void deleteAvailablity(Long id){
        availabilityRepository.deleteById(id);
    }

    public List<Availability> getAvailabilityByEmployeeId(Long employeeId){
        return availabilityRepository.findByEmployee_Id(employeeId);
    }
    //匯入假表
    @Transactional
    public int importFromExcel(MultipartFile file, Long weeklyScheduleId) {
        WeeklySchedule weeklySchedule = weeklyScheduleRepository.findById(weeklyScheduleId)
                .orElseThrow(() -> new RuntimeException("找不到週排 ID：" + weeklyScheduleId));

        availabilityRepository.deleteByWeeklySchedule_Id(weeklyScheduleId);
        availabilityRepository.flush();

        List<Availability> availabilityList = new ArrayList<>();
        Map<String, Integer> importedEmployeeRows = new HashMap<>();

        try (InputStream inputStream = file.getInputStream();
             Workbook workbook = WorkbookFactory.create(inputStream)) {

            Sheet sheet = workbook.getSheetAt(0);

            for (int rowIndex = 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                if (row == null) continue;

                String employeeName = getCellText(row.getCell(1));
                if (employeeName == null || employeeName.isBlank()) continue;

                String trimmedEmployeeName = normalizeImportedName(employeeName);
                if (trimmedEmployeeName.isBlank()) continue;

                Integer previousRow = importedEmployeeRows.putIfAbsent(trimmedEmployeeName, rowIndex + 1);
                if (previousRow != null) {
                    throw new DataValidationException(
                            "Excel 中員工「" + trimmedEmployeeName + "」出現多次，請確認假表內容"
                                    + "（第 " + previousRow + " 列與第 " + (rowIndex + 1) + " 列）"
                    );
                }

                List<Employee> employees = employeeRepository.findAllByNameAndIsActiveTrue(trimmedEmployeeName);

                if (employees.isEmpty()) {
                    System.out.println("找不到員工，略過：" + employeeName);
                    continue;
                }

                if (employees.size() > 1) {
                    throw new DataValidationException(
                            "存在多筆同名的在職員工：" + trimmedEmployeeName + "，請先至員工管理確認資料"
                    );
                }

                Employee employee = employees.get(0);

                for (int colIndex = 2; colIndex <= 8; colIndex++) {
                    String text = getCellText(row.getCell(colIndex));
                    if (text == null || text.isBlank()) continue;

                    text = text.trim().replace(" ", "");



                    LocalDate date = weeklySchedule.getWeekStartDate().plusDays(colIndex - 2);

                    Availability availability = new Availability();
                    availability.setEmployee(employee);
                    availability.setWeeklySchedule(weeklySchedule);
                    availability.setDate(date);
                    availability.setNote(null);

                    try {
                        applyAvailabilityText(availability, text);
                    } catch (DataValidationException e) {
                        throw new DataValidationException(
                                buildImportCellError(rowIndex, trimmedEmployeeName, date, text, e.getMessage()),
                                e
                        );
                    } catch (RuntimeException e) {
                        throw new DataValidationException(
                                buildImportCellError(rowIndex, trimmedEmployeeName, date, text, "格式錯誤"),
                                e
                        );
                    }

                    availabilityList.add(availability);
                }
            }

            availabilityRepository.saveAllAndFlush(availabilityList);
            return availabilityList.size();

        } catch (DataValidationException e) {
            throw e;
        } catch (Exception e) {
            throw new DataValidationException("匯入工讀生假表失敗：" + e.getMessage(), e);
        }
    }

    private void applyAvailabilityText(Availability availability, String text) {
        if (text.equals("整天可")) {
            availability.setAvailabilityType("ALL_DAY");
            availability.setBoundaryTime(null);
            return;
        }

        if (text.endsWith("前")) {
            String timeText = text.replace("前", "");
            availability.setAvailabilityType("BEFORE");
            availability.setBoundaryTime(parseTime(timeText));
            return;
        }

        if (text.endsWith("後")) {
            String timeText = text.replace("後", "");
            availability.setAvailabilityType("AFTER");
            availability.setBoundaryTime(parseTime(timeText));
            return;
        }
        if (text.equals("休")) {
            availability.setAvailabilityType("OFF");
            availability.setBoundaryTime(null);
            return;
        }
        throw new DataValidationException("無法辨識可上班時段：" + text);
    }

    private LocalTime parseTime(String text) {
        if (text.length() != 4) {
            throw new DataValidationException("時間格式錯誤：" + text);
        }

        int hour = Integer.parseInt(text.substring(0, 2));
        int minute = Integer.parseInt(text.substring(2, 4));

        return LocalTime.of(hour, minute);
    }

    private String getCellText(Cell cell) {
        if (cell == null) return null;

        if (cell.getCellType() == CellType.STRING) {
            return cell.getStringCellValue();
        }

        if (cell.getCellType() == CellType.NUMERIC) {
            int value = (int) cell.getNumericCellValue();
            return String.valueOf(value);
        }

        return cell.toString();
    }

    private String normalizeImportedName(String employeeName) {
        return employeeName
                .replace('\u3000', ' ')
                .replace('\u00A0', ' ')
                .strip();
    }

    private String buildImportCellError(
            int rowIndex,
            String employeeName,
            LocalDate date,
            String text,
            String reason
    ) {
        return "第 " + (rowIndex + 1) + " 列、員工 " + employeeName
                + "、日期 " + date
                + "、內容「" + text + "」格式錯誤：" + reason;
    }
}
