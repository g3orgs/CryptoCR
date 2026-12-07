package org.cryptoqr.linux;

import org.cryptoqr.core.CqrCollector;
import org.cryptoqr.core.DemoCollector;

import java.util.List;

final class RestoreSession {
    private final CqrCollector encrypted = new CqrCollector();
    private final DemoCollector demo = new DemoCollector();
    private byte[] archive;
    private String demoText;
    private boolean readingDemo;
    private boolean rejected;

    void accept(List<String> codes) throws Exception {
        for (String code : codes) {
            if (complete()) return;
            boolean candidateDemo = code.trim().startsWith("CQD1");
            if (collected() > 0 && candidateDemo != readingDemo) {
                rejected = true;
                continue;
            }
            try {
                if (candidateDemo) {
                    demoText = demo.add(code);
                } else {
                    archive = encrypted.add(code);
                }
                readingDemo = candidateDemo;
            } catch (IllegalArgumentException error) {
                // A foreign or incomplete frame must not discard the frames already read.
                rejected = true;
            }
        }
    }

    boolean complete() { return archive != null || demoText != null; }
    int collected() { return readingDemo ? demo.collected() : encrypted.collected(); }
    int total() { return readingDemo ? demo.total() : encrypted.total(); }
    byte[] archive() { return archive; }
    String demoText() { return demoText; }
    boolean rejected() { return rejected; }
}
