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

import java.time.Instant;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class NetActivityReportTest {
    @Test void completeChronologicalLogWithLatestAnswersAndContinuation() throws Exception {
        var start=Instant.parse("2026-11-27T23:30:00Z");
        var net=new NetModels.Net("id","NET001","County emergency exercise","Exercise","", "owner","Owner",true,false,start,start.plusSeconds(7200),1,2,"id");
        var q=new NetQuestionModels.Question("q",1,"NET001","BEDS/Meals(#)//",start.plusSeconds(20),true);
        var textQ=new NetQuestionModels.Question("text",2,"NET001","Any needs?",start.plusSeconds(30),false);
        var snapshot=new NetModels.Snapshot(net,List.of(),List.of(),null,Set.of(),null,true,List.of(q,textQ),
            List.of(new NetQuestionModels.Answer("q","N1ABC","5//",start.plusSeconds(50)),
                new NetQuestionModels.Answer("text","N1ABC","Water",start.plusSeconds(60))));
        var messages=new ArrayList<NetModels.Message>();
        messages.add(message("1",start.plusSeconds(2),"N1ABC","Net","Checked in","EVENT"));
        messages.add(message("2",start.plusSeconds(40),"N1ABC","Net","Answer S1: 3//","EVENT"));
        messages.add(message("3",start.plusSeconds(41),"NET001","N2ABC","S1 N1ABC 3//","OUT"));
        messages.add(message("4",start.plusSeconds(20),"NET001","N1ABC",q.wireText(),"OUT"));
        messages.add(message("5",start.plusSeconds(20),"NET001","N2ABC",q.wireText(),"OUT"));
        messages.add(message("6",start.plusSeconds(70),"NET001","N1ABC","Supplies ready","OUT"));
        messages.add(message("7",start.plusSeconds(70),"NET001","N2ABC","Supplies ready","OUT"));
        messages.add(message("8",start.plusSeconds(80),"N1ABC","NET001","ack123","IN"));
        messages.add(message("9",start.plusSeconds(90),"N1ABC","NET001","CI","COMMAND"));
        for(int i=0;i<205;i++) messages.add(message("m"+i,start.plusSeconds(100+i),"N1ABC","Net","Report "+i,"IN"));
        messages.add(message("long",start.plusSeconds(600),"N1ABC","Net","Long entry ".repeat(600)+"END LONG ENTRY","IN"));
        messages.add(message("out",start.plusSeconds(700),"N1ABC","Net","Checked out","EVENT"));
        messages.sort(Comparator.comparing(NetModels.Message::receivedTime));
        byte[] bytes=new NetActivityReport().render(snapshot,messages);
        Files.createDirectories(Path.of("target/ics214-preview"));Files.write(Path.of("target/ics214-preview/report.pdf"),bytes);
        try(var pdf=Loader.loadPDF(bytes)) {
            String text=new PDFTextStripper().getText(pdf);
            assertThat(pdf.getNumberOfPages()).isGreaterThan(2);
            assertThat(text).contains("ACTIVITY LOG (ICS 214)","11/28/2026","UTC","Checked in","Checked out","Net secured", "Meals=5", "Response: 5//", "Water", "Report 204", "END LONG ENTRY", "continuation");
            assertThat(text).doesNotContain("3//","ack123","COMMAND");
            assertThat(text.split("Supplies ready",-1)).hasSize(2);
            var renderer=new PDFRenderer(pdf);
            for(int i:List.of(0,1,pdf.getNumberOfPages()-1)) ImageIO.write(renderer.renderImageWithDPI(i,100),"png",Path.of("target/ics214-preview/page-"+i+".png").toFile());
        }
        if(Files.exists(Path.of("target/ics214-reference.pdf"))) try(var pdf=Loader.loadPDF(Path.of("target/ics214-reference.pdf").toFile())) {
            ImageIO.write(new PDFRenderer(pdf).renderImageWithDPI(0,100),"png",Path.of("target/ics214-preview/reference.png").toFile());
        }
    }
    private NetModels.Message message(String id,Instant time,String from,String to,String content,String direction) {
        return new NetModels.Message(id,"id",from,to,content,time,direction,"RECORDED",null);
    }
}
