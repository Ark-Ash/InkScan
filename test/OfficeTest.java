package ink.scan;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;

public final class OfficeTest {
    private static Map<String, Document> parts(ByteArrayOutputStream bytes, String target) throws Exception {
        Map<String, Document> files = new HashMap<>();
        DocumentBuilderFactory xml = DocumentBuilderFactory.newInstance();
        xml.setNamespaceAware(true);
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[1024];
                for (int n; (n = zip.read(buffer)) != -1;) body.write(buffer, 0, n);
                files.put(entry.getName(), xml.newDocumentBuilder().parse(new ByteArrayInputStream(body.toByteArray())));
            }
        }
        check(files.containsKey("[Content_Types].xml") && files.containsKey("_rels/.rels"), "missing package metadata");
        Element rel = (Element) files.get("_rels/.rels").getElementsByTagName("Relationship").item(0);
        check(target.equals(rel.getAttribute("Target")) && files.containsKey(target), "missing office document");
        return files;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Office.word(bytes, " x < y & z > 0 \r\n\n积分📘\u0001\t值");
        Document word = parts(bytes, "word/document.xml").get("word/document.xml");
        NodeList paragraphs = word.getElementsByTagNameNS("*", "p");
        check(paragraphs.getLength() == 3, "lost blank paragraph or duplicated CRLF");
        check(" x < y & z > 0 ".equals(paragraphs.item(0).getTextContent()), "lost whitespace or punctuation");
        check("积分📘值".equals(paragraphs.item(2).getTextContent()), "lost Unicode or invalid control handling");
        check(word.getElementsByTagNameNS("*", "tab").getLength() == 1, "missing Word tab");

        bytes.reset();
        Office.excel(bytes, "编号\t\t结果\r\n0012\t=2+3\tA&B\n" + String.join("", Collections.nCopies(26, "\t")) + "末列");
        Map<String, Document> book = parts(bytes, "xl/workbook.xml");
        check(book.containsKey("xl/_rels/workbook.xml.rels"), "missing workbook relationships");
        Document sheet = book.get("xl/worksheets/sheet1.xml");
        check(sheet.getElementsByTagNameNS("*", "f").getLength() == 0, "untrusted formula");
        Map<String, String> cells = new HashMap<>();
        NodeList list = sheet.getElementsByTagNameNS("*", "c");
        for (int i = 0; i < list.getLength(); i++) {
            Element cell = (Element) list.item(i);
            check("inlineStr".equals(cell.getAttribute("t")), "expected literal string");
            cells.put(cell.getAttribute("r"), cell.getTextContent());
        }
        check("结果".equals(cells.get("C1")) && "0012".equals(cells.get("A2")), "lost columns or leading zeroes");
        check("=2+3".equals(cells.get("B2")) && "A&B".equals(cells.get("C2")), "changed cell content");
        check("末列".equals(cells.get("AA3")), "column after Z");
        System.out.println("OfficeTest OK");
    }
}
