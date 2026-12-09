package com.callos.platform.exports;

import com.callos.platform.calls.CallLogService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Generates formula-safe UTF-8 CSV and standards-compliant OpenXML XLSX workbooks
 * without external binary dependencies (EXP-001, TBD-020).
 */
public final class TabularExportWriter {

    private TabularExportWriter() {}

    public static byte[] writeCsv(List<String> headers, List<List<String>> rows) {
        StringBuilder sb = new StringBuilder();
        appendCsvRow(sb, headers);
        for (List<String> row : rows) {
            appendCsvRow(sb, row);
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] writeXlsx(
            String sheetName, List<String> headers, List<List<String>> rows) {
        String safeSheetName = sanitizeXml(
                (sheetName == null || sheetName.isBlank()) ? "Export" : sheetName.trim());
        if (safeSheetName.length() > 31) {
            safeSheetName = safeSheetName.substring(0, 31);
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            writeZipEntry(
                    zip,
                    "[Content_Types].xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                            + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                            + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                            + "</Types>");

            writeZipEntry(
                    zip,
                    "_rels/.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                            + "</Relationships>");

            writeZipEntry(
                    zip,
                    "xl/_rels/workbook.xml.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                            + "</Relationships>");

            writeZipEntry(
                    zip,
                    "xl/workbook.xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                            + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                            + "<sheets><sheet name=\""
                            + safeSheetName
                            + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets>"
                            + "</workbook>");

            writeZipEntry(zip, "xl/worksheets/sheet1.xml", buildWorksheetXml(headers, rows));
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to build XLSX export archive", ex);
        }
        return baos.toByteArray();
    }

    private static String buildWorksheetXml(List<String> headers, List<List<String>> rows) {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
                .append("<sheetData>");

        int rowIdx = 1;
        appendXlsxRow(xml, rowIdx++, headers);
        for (List<String> row : rows) {
            appendXlsxRow(xml, rowIdx++, row);
        }

        xml.append("</sheetData></worksheet>");
        return xml.toString();
    }

    private static void appendXlsxRow(StringBuilder xml, int rowNum, List<String> cells) {
        xml.append("<row r=\"").append(rowNum).append("\">");
        for (int c = 0; c < cells.size(); c++) {
            String cellRef = columnLetter(c) + rowNum;
            String val = guardFormula(cells.get(c));
            xml.append("<c r=\"")
                    .append(cellRef)
                    .append("\" t=\"inlineStr\"><is><t>")
                    .append(sanitizeXml(val))
                    .append("</t></is></c>");
        }
        xml.append("</row>");
    }

    private static void appendCsvRow(StringBuilder sb, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(CallLogService.csvCell(cells.get(i)));
        }
        sb.append('\n');
    }

    private static void writeZipEntry(ZipOutputStream zip, String name, String content)
            throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    static String columnLetter(int zeroBasedIndex) {
        StringBuilder col = new StringBuilder();
        int idx = zeroBasedIndex;
        while (idx >= 0) {
            col.insert(0, (char) ('A' + (idx % 26)));
            idx = (idx / 26) - 1;
        }
        return col.toString();
    }

    static String guardFormula(String raw) {
        String safe = raw == null ? "" : raw;
        if (!safe.isEmpty()) {
            char first = safe.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@') {
                return "'" + safe;
            }
        }
        return safe;
    }

    static String sanitizeXml(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            switch (ch) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&apos;");
                default -> {
                    if (ch >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') {
                        out.append(ch);
                    }
                }
            }
        }
        return out.toString();
    }
}
