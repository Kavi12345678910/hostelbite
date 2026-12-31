package com.hostel.foodmanagement.service;

import com.hostel.foodmanagement.service.FoodService.Report;
import java.io.*;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

@Component
public class ReportExport {
    private static final String[] HEADERS={"Date","Meal","Selected","Collected","Missed","Walk-ins",
            "Prepared kg","Distributed kg","Left kg"};

    private List<Object[]> table(Report r) {
        List<Object[]> rows=new ArrayList<>();
        for (var m:r.rows()) rows.add(new Object[]{m.date().toString(),m.meal(),m.selected(),m.collected(),
                m.missed(),m.extra(),m.prepared(),m.distributed(),m.leftover()});
        rows.add(new Object[]{"Total","",r.selected(),r.collected(),r.missed(),r.extra(),
                r.prepared(),r.distributed(),r.leftover()});
        return rows;
    }

    private String title(Report r) {
        return "HostelBite  /  "+(r.meal().isBlank()?"All meals":r.meal())+"  /  "+r.from()+" to "+r.to()+" IST";
    }

    private String summary(Report r) {
        return "Food logged: "+r.recorded()+" of "+r.rows().size()+" closed meals     |     Waste: "+
                (r.waste()==null?"N/A":r.waste()+"%")+"     |     Missing weights are excluded from totals.";
    }

    public byte[] excel(Report report) throws IOException {
        try (var book=new XSSFWorkbook();var out=new ByteArrayOutputStream()) {
            var sheet=book.createSheet("Food and attendance");
            var style=book.createCellStyle();
            var font=book.createFont();
            font.setBold(true);
            font.setColor(IndexedColors.WHITE.getIndex());
            style.setFont(font);
            style.setFillForegroundColor(IndexedColors.DARK_GREEN.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            sheet.createRow(0).createCell(0).setCellValue(title(report));
            sheet.createRow(1).createCell(0).setCellValue(summary(report));
            var header=sheet.createRow(3);
            for (int i=0;i<HEADERS.length;i++) {
                sheet.setColumnWidth(i,18*256);
                var cell=header.createCell(i);
                cell.setCellValue(HEADERS[i]);
                cell.setCellStyle(style);
            }
            sheet.createFreezePane(2,4);
            int line=4;
            for (var values:table(report)) {
                var row=sheet.createRow(line++);
                for (int i=0;i<values.length;i++) {
                    var cell=row.createCell(i);
                    if (values[i] instanceof Number n) cell.setCellValue(n.doubleValue());
                    else if (values[i]!=null) cell.setCellValue(values[i].toString());
                    if (line==5+report.rows().size()) cell.setCellStyle(style);
                }
            }
            book.write(out);
            return out.toByteArray();
        }
    }

    private void text(PDPageContentStream page,PDFont font,int size,int x,int y,String text) throws IOException {
        page.beginText();
        page.setFont(font,size);
        page.newLineAtOffset(x,y);
        page.showText(text);
        page.endText();
    }

    public byte[] pdf(Report report) throws IOException {
        var normal=new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        var bold=new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        var rows=table(report);
        int[] x={30,112,202,276,355,418,486,589,702};
        try (var doc=new PDDocument();var out=new ByteArrayOutputStream()) {
            for (int start=0;start<rows.size();start+=22) {
                var page=new PDPage(new PDRectangle(842,595));
                doc.addPage(page);
                try (var stream=new PDPageContentStream(doc,page)) {
                    stream.setNonStrokingColor(0.02f,0.32f,0.24f);
                    text(stream,bold,17,30,552,title(report));
                    text(stream,normal,11,30,526,summary(report));
                    for (int i=0;i<HEADERS.length;i++) text(stream,bold,10,x[i],493,HEADERS[i]);
                    for (int j=start;j<Math.min(start+22,rows.size());j++) {
                        var row=rows.get(j);
                        for (int i=0;i<row.length;i++)
                            text(stream,j==rows.size()-1?bold:normal,10,x[i],469-19*(j-start),Objects.toString(row[i],"-"));
                    }
                    text(stream,normal,10,30,28,"Walk-ins are included in collected. A dash means no measurement.");
                    text(stream,bold,10,728,28,"Page "+doc.getNumberOfPages());
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
