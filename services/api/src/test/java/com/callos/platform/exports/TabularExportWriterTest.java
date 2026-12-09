package com.callos.platform.exports;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;

class TabularExportWriterTest {

    @Test
    void writesFormulaSafeCsvAndValidOpenXmlXlsxArchive() throws Exception {
        byte[] csv = TabularExportWriter.writeCsv(
                List.of("Client", "Formula"),
                List.of(List.of("Acme", "=SUM(A1:A2)")));
        String csvStr = new String(csv, StandardCharsets.UTF_8);
        assertThat(csvStr).contains("\"Client\",\"Formula\"");
        assertThat(csvStr).contains("\"'=SUM(A1:A2)\"");

        byte[] xlsx = TabularExportWriter.writeXlsx(
                "Summary & Data",
                List.of("Name", "Payload"),
                List.of(List.of("Mehta <Corp>", "=CMD()")));

        assertThat(xlsx.length).isGreaterThan(100);
        assertThat(xlsx[0]).isEqualTo((byte) 'P');
        assertThat(xlsx[1]).isEqualTo((byte) 'K');

        Set<String> entries = new HashSet<>();
        String worksheetXml = "";
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.add(entry.getName());
                if ("xl/worksheets/sheet1.xml".equals(entry.getName())) {
                    worksheetXml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        assertThat(entries).contains(
                "[Content_Types].xml",
                "_rels/.rels",
                "xl/workbook.xml",
                "xl/_rels/workbook.xml.rels",
                "xl/worksheets/sheet1.xml");
        assertThat(worksheetXml).contains("Mehta &lt;Corp&gt;").contains("&apos;=CMD()");
    }
}
