package com.athit.remotecontroller;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Offline starter dialogue layer. This is intentionally a small intent-based
 * fallback, not a generative language model. A local LLM runtime can replace it.
 */
public final class LocalMiraBrain {
    private final ArrayDeque<String> history = new ArrayDeque<>();
    private int turn = 0;

    public synchronized String reply(String raw) {
        String q = raw == null ? "" : raw.trim();
        if (q.isEmpty()) return "พิมพ์ข้อความที่อยากคุยกับมีร่าได้เลยนะ";
        history.addLast("ผู้ใช้: " + q);
        while (history.size() > 8) history.removeFirst();
        turn++;
        String s = q.toLowerCase(Locale.ROOT);
        String answer;
        if (contains(s, "สวัสดี", "หวัดดี", "hello", "hi")) {
            answer = "สวัสดีค่ะ 😊 มีร่าอยู่ตรงนี้แล้ว วันนี้อยากให้ช่วยเรื่องอะไรคะ";
        } else if (contains(s, "ชื่ออะไร", "ชื่อเธอ", "เธอชื่อ")) {
            answer = "มีร่าค่ะ เป็นผู้ช่วยที่กำลังพัฒนาให้ทำงานบนมือถือเครื่องนี้";
        } else if (contains(s, "ทำอะไรได้", "ช่วยอะไรได้", "ความสามารถ")) {
            answer = "ตอนนี้ฉันคุยแบบออฟไลน์ขั้นพื้นฐานและแสดงตัวลอยหน้าจอได้ค่ะ กำลังพัฒนาสมองโมเดลในเครื่อง การฟังเสียง และการวิเคราะห์ภาพหน้าจอ";
        } else if (contains(s, "เห็นหน้าจอ", "ดูหน้าจอ", "มองหน้าจอ")) {
            answer = ScreenCaptureService.isActive()
                    ? (ScreenCaptureService.getLatestFrame() == null
                        ? "อนุญาตจับภาพแล้ว แต่ยังไม่มีภาพล่าสุดค่ะ"
                        : "มีภาพหน้าจออยู่ในเครื่องแล้วค่ะ ขั้นต่อไปจะเพิ่มโมดูลวิเคราะห์ภาพในเครื่อง")
                    : "ยังไม่ได้อนุญาตให้มีร่าดูหน้าจอค่ะ กดปุ่มอนุญาตแชร์หน้าจอในหน้าแอปก่อนนะ";
        } else if (contains(s, "เล่นเกม", "ตกปลา", "เกม")) {
            answer = "ฉันช่วยวางแผนเล่นเกมได้ค่ะ แต่ตอนนี้ยังไม่ควบคุมเกมอัตโนมัติเอง จนกว่าจะติดตั้งและทดสอบโมดูลวิเคราะห์กับระบบควบคุมให้ปลอดภัย";
        } else if (contains(s, "จำได้ไหม", "จำอะไร", "ความจำ")) {
            answer = "ตอนนี้เก็บบริบทการสนทนาสั้น ๆ ไว้ในหน่วยความจำชั่วคราวระหว่างเปิดแอปเท่านั้น ยังไม่ใช่ระบบความจำถาวรค่ะ";
        } else if (contains(s, "ขอบคุณ", "แต้งกิ้ว", "thank")) {
            answer = "ยินดีค่ะ 😊 ถ้ามีอะไรให้ช่วย บอกมีร่าได้เลย";
        } else if (contains(s, "ช่วย", "ทำให้", "อยากได้")) {
            answer = "ได้ค่ะ เล่าเป้าหมายให้มีร่าฟังอีกนิดนะ ตอนนี้สมองออฟไลน์รุ่นทดลองยังตอบได้จำกัด และจะไม่แกล้งทำเป็นเข้าใจถ้าไม่แน่ใจ";
        } else {
            answer = "มีร่าได้รับข้อความแล้วค่ะ แต่สมองออฟไลน์รุ่นทดลองยังตอบเรื่องนี้ได้ไม่ดีพอ เมื่อเพิ่มโมเดลภาษาในเครื่องแล้วจะสนทนาได้เป็นธรรมชาติกว่านี้";
        }
        history.addLast("มีร่า: " + answer);
        while (history.size() > 8) history.removeFirst();
        return answer;
    }

    private boolean contains(String value, String... terms) {
        for (String term : terms) if (value.contains(term)) return true;
        return false;
    }
}
