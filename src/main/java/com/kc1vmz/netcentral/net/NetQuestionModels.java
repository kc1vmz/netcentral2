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
import java.util.List;

public final class NetQuestionModels {
    private NetQuestionModels() {
    }

    public record Question(String id, int number, String callsign, String question, Instant askedAt, boolean strip) {
        public Question(String id, int number, String callsign, String question, Instant askedAt) {
            this(id, number, callsign, question, askedAt, false);
        }
        public String getIdentifier() { return strip ? "S" + number : Integer.toString(number); }
        public String wireText() { return strip ? "QS " + getIdentifier() + "/" + question : "Q " + number + " " + question; }
        public List<StripFormat.Field> getFields() { return strip ? StripFormat.definition(question).fields() : List.of(); }

    }

    public record Answer(String questionId, String callsign, String answer, Instant answeredAt) {
    }

    public record QuestionRequest(String question, boolean strip) {
        public QuestionRequest(String question) { this(question, false); }
    }

    public record AnswerRequest(String callsign, String answer) {
    }
}
