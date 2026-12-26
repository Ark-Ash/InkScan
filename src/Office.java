package ink.scan;
import static ink.scan.Lang.t;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Minimal editable OOXML documents. The caller supplies an output stream, closed on completion. */
final class Office {
    private static final String NS = "http://schemas.openxmlformats.org/";
    private static final String REL = NS + "officeDocument/2006/relationships";
    private static final String SHEET = NS + "spreadsheetml/2006/main";
    private static final String TYPES = "application/vnd.openxmlformats-officedocument.";

    private static void entry(ZipOutputStream out, String name, String xml) throws IOException {
        out.putNextEntry(new ZipEntry(name));
        out.write(xml.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }

    private static String link(String type, String path) {
        return "<Relationships xmlns=\"" + NS + "package/2006/relationships\"><Relationship Id=\"rId1\" Type=\""
                + REL + "/" + type + "\" Target=\"" + path + "\"/></Relationships>";
    }

    private static String part(String path, String type) {
        return "<Override PartName=\"/" + path + "\" ContentType=\"" + TYPES + type + "+xml\"/>";
    }

    private static void metadata(ZipOutputStream out, String main, String parts) throws IOException {
        entry(out, "[Content_Types].xml", "<Types xmlns=\"" + NS + "package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" + parts + "</Types>");
        entry(out, "_rels/.rels", link("officeDocument", main));
    }

    private static String escape(String s) {
        return s.replaceAll("[^\\x20-\\uD7FF\\uE000-\\uFFFD\\x{10000}-\\x{10FFFF}\\t]", "")
                .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static void word(OutputStream stream, String text) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(stream)) {
            String main = "word/document.xml";
            metadata(out, main, part(main, "wordprocessingml.document.main"));
            out.putNextEntry(new ZipEntry(main));
            Writer xml = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
            xml.write("<w:document xmlns:w=\"" + NS + "wordprocessingml/2006/main\"><w:body>");
            for (String line : text.split("\\r\\n?|\\n", -1)) {
                xml.write("<w:p><w:r><w:t xml:space=\"preserve\">");
                xml.write(escape(line).replace("\t", "</w:t><w:tab/><w:t xml:space=\"preserve\">"));
                xml.write("</w:t></w:r></w:p>");
            }
            xml.write("</w:body></w:document>");
            xml.flush();
        }
    }

    private static String column(int index) {
        String name = "";
        while (index > 0) {
            index--;
            name = (char) ('A' + index % 26) + name;
            index /= 26;
        }
        return name;
    }

    static void excel(OutputStream stream, String tsv) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(stream)) {
            String main = "xl/workbook.xml", sheet = "xl/worksheets/sheet1.xml";
            metadata(out, main, part(main, "spreadsheetml.sheet.main") + part(sheet, "spreadsheetml.worksheet"));
            entry(out, main, "<workbook xmlns=\"" + SHEET + "\" xmlns:r=\"" + REL
                    + t("\"><sheets><sheet name=\"识别结果\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>","\"><sheets><sheet name=\"Results\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>"));
            entry(out, "xl/_rels/workbook.xml.rels", link("worksheet", "worksheets/sheet1.xml"));
            out.putNextEntry(new ZipEntry(sheet));
            Writer xml = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
            xml.write("<worksheet xmlns=\"" + SHEET + "\"><sheetFormatPr defaultColWidth=\"20\" defaultRowHeight=\"18\"/><sheetData>");
            int row = 0;
            for (String line : tsv.split("\\r\\n?|\\n", -1)) {
                xml.write("<row r=\"" + ++row + "\">");
                int col = 0;
                for (String value : line.split("\t", -1)) {
                    if (++col > 16384 || value.length() > 32767) throw new IOException("Excel limit exceeded");
                    if (value.isEmpty()) continue;
                    xml.write("<c r=\"" + column(col) + row + "\" t=\"inlineStr\"><is><t xml:space=\"preserve\">");
                    xml.write(escape(value));
                    xml.write("</t></is></c>");
                }
                xml.write("</row>");
            }
            xml.write("</sheetData></worksheet>");
            xml.flush();
        }
    }
}
