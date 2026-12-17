package edu.uark.hillpark.occupancy;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

// Claude's assistance: reads the parking counts from Excel
public final class ParkingExcelReader {

    // Claude's assistance: the sheet's hour column labels in order
    public static final List<String> HOURS = List.of(
            "7AM-8AM", "8AM-9AM", "9AM-10AM", "10AM-11AM", "11AM-12PM", "12PM-1PM", "1PM-2PM",
            "2PM-3PM", "3PM-4PM", "4PM-5PM", "5PM-6PM", "6PM-7PM", "7PM-8PM");

    public static final int FIRST_HOUR = 7;

    static final String SHEET = "Hourly Parking Data";

    // Claude's assistance: record for one hourly count
    public record HourlyCount(String lot, double lat, double lng, int inventory, int hourIndex, LocalDate date, int occupied) { }

    private static final DataFormatter FMT = new DataFormatter();

    private ParkingExcelReader() { }

    // Claude's assistance: opens the workbook and finds the hourly sheet
    public static List<HourlyCount> readHourly(InputStream workbook) throws IOException {
        try (Workbook wb = WorkbookFactory.create(workbook)) {
            Sheet s = wb.getSheet(SHEET);
            if (s == null) throw new IllegalArgumentException("Sheet not found: " + SHEET);
            return readHourly(s);
        }
    }

    // Claude's assistance: reads each row's counts
    static List<HourlyCount> readHourly(Sheet s) {
        Row header = s.getRow(0);
        int lastCol = header.getLastCellNum();
        LocalDate[] dates = new LocalDate[lastCol];
        for (int c = 5; c < lastCol; c++) dates[c] = date(header.getCell(c));

        List<HourlyCount> out = new ArrayList<>();
        for (int r = 1; r <= s.getLastRowNum(); r++) {
            Row row = s.getRow(r);
            if (row == null) continue;
            String lot = text(row.getCell(0));
            int hour = HOURS.indexOf(text(row.getCell(4)));
            double lat = num(row.getCell(1)), lng = num(row.getCell(2));
            int inventory = (int) Math.round(num(row.getCell(3)));
            if (lot.isBlank() || hour < 0 || inventory <= 0) continue;
            for (int c = 5; c < lastCol; c++) {
                Cell cell = row.getCell(c);
                if (dates[c] == null || isBlank(cell)) continue;
                out.add(new HourlyCount(lot, lat, lng, inventory, hour, dates[c], (int) Math.round(num(cell))));
            }
        }
        return out;
    }

    // ---------- cell helpers (formulas, blanks, numbers stored as text) ----------

    // Claude's assistance: cell helpers for reading Excel values
    private static CellType type(Cell c) {
        return c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
    }

    private static boolean isBlank(Cell c) {
        return c == null || type(c) == CellType.BLANK || (type(c) == CellType.STRING && c.getStringCellValue().isBlank());
    }

    private static String text(Cell c) {
        if (isBlank(c)) return "";
        return switch (type(c)) {
            case STRING -> c.getStringCellValue().trim();
            case NUMERIC -> FMT.formatCellValue(c).trim();   // 209 -> "209", not "209.0"
            default -> "";
        };
    }

    private static double num(Cell c) {
        if (isBlank(c)) return 0;
        if (type(c) == CellType.NUMERIC) return c.getNumericCellValue();
        try {
            return Double.parseDouble(text(c));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static LocalDate date(Cell c) {
        if (isBlank(c) || type(c) != CellType.NUMERIC || !DateUtil.isCellDateFormatted(c)) return null;
        return c.getLocalDateTimeCellValue().toLocalDate();
    }
}
