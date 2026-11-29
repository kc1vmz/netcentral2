package com.kc1vmz.netcentral.net;

/*
    Net Central
    Copyright (c) 2025, 2026 John Rokicki KC1VMZ

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.

    http://www.kc1vmz.com
*/

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

/** Completed-net activity log following FEMA ICS 214 v3.1. */
public final class NetActivityReport {
    private static final float WIDTH=548, LEFT=32, SIZE=9, LEADING=11;
    private static final float[] COLUMNS={105,443};
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss").withZone(ZoneOffset.UTC);
    private record Activity(Instant time, String detail) {}

    public byte[] render(NetModels.Snapshot snapshot, List<NetModels.Message> messages) throws IOException {
        var net=snapshot.net();
        if(net.endTime()==null) throw new IllegalArgumentException("Completed net required");
        List<Activity> activities=new ArrayList<>();
        activities.add(new Activity(net.startTime(),"Net started: "+net.callsign()));
        Set<String> questionWires=new HashSet<>(), answerWires=new HashSet<>();
        for(var q:snapshot.questions()) questionWires.add(q.wireText());
        // Answers are taken only from the current answer table, never from correction history.
        for(var m:messages) if(m.direction().equals("EVENT") && m.message().startsWith("Answer ")) {
            int colon=m.message().indexOf(": ");
            if(colon>0) {
                String identifier=m.message().substring(7,colon), value=m.message().substring(colon+2);
                answerWires.add(m.callsignFrom()+": "+value);
                answerWires.add(identifier+" "+m.callsignFrom()+" "+value);
            }
        }
        for(int i=0;i<messages.size();i++) {
            var m=messages.get(i);
            if(m.receivedTime().isBefore(net.startTime()) || m.receivedTime().isAfter(net.endTime())) continue;
            if(m.direction().equals("EVENT")) {
                if(Set.of("Checked in","Checked out").contains(m.message()))
                    activities.add(new Activity(m.receivedTime(),m.callsignFrom()+": "+m.message()));
                continue;
            }
            if(!Set.of("IN","OUT","STATUS","INBOUND").contains(m.direction())
                    || m.message().strip().matches("(?i)(ack|rej)[A-Za-z0-9]{1,5}")
                    || questionWires.contains(m.message()) || answerWires.contains(m.message())) continue;
            var targets=new LinkedHashMap<String,String>();targets.put(m.recipient(),m.delivery());
            // Coalesce adjacent fan-out copies, but never merge a repeated send to the same recipient.
            if(m.direction().equals("OUT")) while(i+1<messages.size()) {
                var next=messages.get(i+1);
                if(!next.direction().equals("OUT") || !next.callsignFrom().equals(m.callsignFrom())
                    || !next.message().equals(m.message()) || targets.containsKey(next.recipient())
                    || next.receivedTime().isAfter(m.receivedTime().plusSeconds(1))
                    || next.receivedTime().isAfter(net.endTime())) break;
                targets.put(next.recipient(),next.delivery());i++;
            }
            String recipients=targets.entrySet().stream().map(e->e.getKey()+" ["+e.getValue()+"]")
                .collect(java.util.stream.Collectors.joining(", "));
            activities.add(new Activity(m.receivedTime(),"Message "+m.callsignFrom()+" -> "+recipients+": "+m.message()));
        }
        for(var q:snapshot.questions()) {
            String label=(q.strip()?"Strip ":"Question ")+q.getIdentifier();
            var recipients=new TreeSet<String>();
            for(var m:messages) if(m.direction().equals("OUT") && m.message().equals(q.wireText())) recipients.add(m.recipient());
            activities.add(new Activity(q.askedAt(),label+" from "+q.callsign()+": "+q.question()
                +(recipients.isEmpty()?"":"; Recipients: "+String.join(", ",recipients))));
            for(var a:snapshot.answers()) if(a.questionId().equals(q.id())) {
                String content=a.answer();
                if(q.strip()) {
                    String[] values=a.answer().substring(0,a.answer().length()-2).split("/",-1);
                    var fields=q.getFields();var readable=new ArrayList<String>();
                    for(int f=0;f<fields.size();f++) readable.add(fields.get(f).label()+"="+(values[f].isBlank()?"Unknown":values[f]));
                    content=String.join("; ",readable)+"; Response: "+a.answer();
                }
                activities.add(new Activity(a.answeredAt(),"Answer "+q.getIdentifier()+" from "+a.callsign()+": "+content));
            }
        }
        activities.add(new Activity(net.endTime(),"Net secured: "+net.callsign()));
        activities.removeIf(a->a.time()==null || a.time().isBefore(net.startTime()) || a.time().isAfter(net.endTime()));
        activities.sort(Comparator.comparing(Activity::time));
        try(var document=new PDDocument();var input=PDDocument.class.getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
            var font=PDType0Font.load(document,input);
            List<Row> common=List.of(row(font,new float[]{274,274},"1. Incident Name: "+net.name(),"2. Operational Period (UTC)\nFrom: "+DATE.format(net.startTime())+"\nTo: "+DATE.format(net.endTime())));
            List<Row> first=new ArrayList<>(List.of(row(font,new float[]{183,182,183},"3. Name: "+net.callsign(),"4. ICS Position:","5. Home Agency (and Unit):"),
                row(font,new float[]{WIDTH},"6. Resources Assigned:"),
                row(font,new float[]{183,182,183},"Name","ICS Position","Home Agency (and Unit)"),
                new Row(new float[]{183,182,183},List.of(List.of(""),List.of(""),List.of("")),16)));
            for(int blank=0;blank<7;blank++) first.add(new Row(new float[]{183,182,183},List.of(List.of(""),List.of(""),List.of("")),16));
            List<List<Row>> pages=new ArrayList<>();List<Row> page=new ArrayList<>();
            float commonHeight=(float)common.stream().mapToDouble(Row::height).sum()+40;
            float available=736-106-commonHeight-(float)first.stream().mapToDouble(Row::height).sum();
            float used=0;
            for(var a:activities) {
                var lines=wrap(font,a.detail(),COLUMNS[1]-10);int at=0;
                while(at<lines.size()) {
                    int room=(int)((available-used-8)/LEADING);
                    if(room<2) {pages.add(page);page=new ArrayList<>();used=0;available=736-106-commonHeight;continue;}
                    int end=Math.min(lines.size(),at+room);
                    var time=wrap(font,DATE.format(a.time())+(at>0?" (cont.)":""),COLUMNS[0]-10);
                    int count=Math.max(time.size(),end-at);
                    float height=Math.max(20,count*LEADING+8);
                    if(used+height>available){pages.add(page);page=new ArrayList<>();used=0;available=736-106-commonHeight;continue;}
                    page.add(new Row(COLUMNS,List.of(time,List.copyOf(lines.subList(at,end))),height));used+=height;at=end;
                }
            }
            if(!page.isEmpty())pages.add(page);
            for(int index=0;index<pages.size();index++) {
                var sheet=new PDPage(PDRectangle.LETTER);document.addPage(sheet);
                try(var stream=new PDPageContentStream(document,sheet)) {
                    var titleFont=new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA_BOLD);
                    String title="ACTIVITY LOG (ICS 214)";
                    stream.beginText();stream.setFont(titleFont,14);stream.newLineAtOffset((612-titleFont.getStringWidth(title)/1000*14)/2,752);stream.showText(title);stream.endText();
                    float y=736;for(var r:common)y=draw(stream,font,r,y,false);
                    if(index==0)for(var r:first)y=draw(stream,font,r,y,false);
                    y=draw(stream,font,row(font,new float[]{WIDTH},index==0?"7. Activity Log:":"7. Activity Log (continuation):"),y,false);
                    y=draw(stream,font,row(font,COLUMNS,"Date/Time (UTC)","Notable Activities"),y,false);
                    for(var r:pages.get(index))y=draw(stream,font,r,y,false);
                    while(y-20>=106)y=draw(stream,font,row(font,COLUMNS,"",""),y,false);
                    if(y>92)draw(stream,font,new Row(COLUMNS,List.of(List.of(""),List.of("")),y-92),y,false);
                    draw(stream,font,row(font,new float[]{183,182,183},"8. Prepared by: Name:","Position/Title:","Signature:"),92,false);
                    draw(stream,font,row(font,new float[]{274,274},"ICS 214 | Page "+(index+1)+" of "+pages.size(),"Date/Time:"),72,false);
                }
            }
            document.getDocumentInformation().setTitle("ICS 214 - "+net.name());
            var bytes=new ByteArrayOutputStream();document.save(bytes);return bytes.toByteArray();
        }
    }

    private static String text(String value) { return value == null ? "" : value; }
    private record Row(float[] widths, List<List<String>> cells, float height) {}

    private Row row(PDType0Font font, float[] widths, String... values) throws IOException {
        List<List<String>> cells = new ArrayList<>(); int lines = 1;
        for (int i = 0; i < values.length; i++) {
            List<String> wrapped = wrap(font, text(values[i]), widths[i] - 10);
            cells.add(wrapped); lines = Math.max(lines, wrapped.size());
        }
        return new Row(widths, cells, Math.max(20, lines * LEADING + 8));
    }

    private List<String> wrap(PDType0Font font, String text, float width) throws IOException {
        List<String> lines = new ArrayList<>(); StringBuilder line = new StringBuilder();
        for (int code : text.codePoints().toArray()) {
            if (code == '\n' || code == '\r') { lines.add(line.toString()); line.setLength(0); continue; }
            String character = new String(Character.toChars(code));
            try { font.encode(character); } catch (IllegalArgumentException unsupported) { character = "?"; }
            if (font.getStringWidth(line + character) / 1000 * SIZE > width) {
                int space = line.lastIndexOf(" ");
                if (space > 0) {
                    lines.add(line.substring(0, space));
                    line.delete(0, space + 1);
                } else {
                    lines.add(line.toString()); line.setLength(0);
                }
            }
            line.append(character);
        }
        lines.add(line.toString()); return lines;
    }

    private float draw(PDPageContentStream stream, PDType0Font font, Row row, float top, boolean dark) throws IOException {
        float x = LEFT;
        for (int i = 0; i < row.widths().length; i++) {
            if (dark) { stream.setNonStrokingColor(.18f); stream.addRect(x, top-row.height(), row.widths()[i], row.height()); stream.fill(); }
            stream.setStrokingColor(0f); stream.setLineWidth(.6f);
            stream.addRect(x, top-row.height(), row.widths()[i], row.height()); stream.stroke();
            stream.setNonStrokingColor(dark ? 1f : 0f); stream.beginText(); stream.setFont(font, SIZE);
            stream.setLeading(LEADING); stream.newLineAtOffset(x+5, top-12);
            for (String line : row.cells().get(i)) { stream.showText(line); stream.newLine(); }
            stream.endText(); x += row.widths()[i];
        }
        return top-row.height();
    }
}
