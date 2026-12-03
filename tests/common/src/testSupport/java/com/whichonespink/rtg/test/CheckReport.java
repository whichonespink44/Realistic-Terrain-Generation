package com.whichonespink.rtg.test;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * Records ordered standalone check groups without controlling their execution or fixture lifetime.
 *
 * <p>Snapshots remain incomplete until every group and cleanup have passed. A stopped process leaves
 * an incomplete report, while a caught failure records the original exception and unreached groups.
 * Report files belong to one task and are replaced at the beginning of each invocation.</p>
 */
public final class CheckReport {

    private final String suite;
    private final Path html;
    private final Path xml;
    private final String started = Instant.now().toString();
    private final List<Result> results = new ArrayList<>();
    private int next;
    private Result active;
    private boolean complete;
    private Throwable failure;

    public CheckReport(String suite, Path html, Path xml, List<String> names) throws IOException {

        this.suite = suite;
        this.html = html;
        this.xml = xml;
        if (names.isEmpty() || new HashSet<>(names).size() != names.size()) {
            throw new IllegalArgumentException("Check names must be nonempty and unique");
        }

        for (String name : names) {
            results.add(new Result(name));
        }

        Files.createDirectories(html.toAbsolutePath().getParent());
        Files.createDirectories(xml.toAbsolutePath().getParent());
        Files.deleteIfExists(html);
        Files.deleteIfExists(xml);
        write();
    }

    public void start(String name) throws IOException {

        if (complete || failure != null || active != null || next >= results.size()
            || !results.get(next).name.equals(name)) {
            throw new IllegalStateException("Unexpected check: " + name);
        }

        active = results.get(next++);
        active.status = "RUNNING";
        active.started = System.nanoTime();
        write();
    }

    public void passed() throws IOException {

        if (active == null) {
            throw new IllegalStateException("No running check");
        }

        active.seconds = (System.nanoTime() - active.started) / 1_000_000_000.0;
        active.status = "PASS";
        System.out.printf(Locale.ROOT, "PASS  %s  %.3f s%n", active.name, active.seconds);
        active = null;
        write();
    }

    public void complete() throws IOException {

        if (active != null || next != results.size() || failure != null) {
            throw new IllegalStateException("Checks haven't all passed");
        }

        complete = true;
        write();
        System.out.println(suite + ": " + results.size() + " groups passed");
        System.out.println("Report: " + html.toAbsolutePath());
    }

    public void failed(Throwable cause) {

        failure = cause;
        complete = false;
        if (active != null) {
            active.seconds = (System.nanoTime() - active.started) / 1_000_000_000.0;
            active.status = "FAIL";
            active.failure = cause;
            System.err.println("FAIL  " + active.name + ": " + cause);
            active = null;
        }

        for (Result result : results) {
            if (result.status.equals("NOT REACHED")) {
                System.err.println("NOT REACHED  " + result.name);
            }
        }

        try {
            write();
            System.err.println("Report: " + html.toAbsolutePath());
        }
        catch (IOException | RuntimeException reportFailure) {
            if (reportFailure != cause) {
                cause.addSuppressed(reportFailure);
            }

            System.err.println("Could not write test report: " + reportFailure);
        }
    }

    private void write() throws IOException {

        String state = "INCOMPLETE";
        if (failure != null) {
            state = "FAILED";
        }
        else if (complete) {
            state = "PASSED";
        }

        int failures = 0;
        int skipped = 0;
        double seconds = 0;
        for (Result result : results) {
            if (result.failure != null) {
                failures++;
            }
            else if (!result.status.equals("PASS")) {
                skipped++;
            }

            seconds += result.seconds;
        }

        // A suite-level error prevents unfinished snapshots from looking like successful XML results.
        boolean suiteError = !complete && failures == 0;
        StringBuilder document = new StringBuilder("<?xml version='1.0' encoding='UTF-8'?>\n");
        document.append("<testsuite name='").append(escape(suite)).append("' tests='")
            .append(results.size() + (suiteError ? 1 : 0)).append("' failures='").append(failures)
            .append("' errors='").append(suiteError ? 1 : 0).append("' skipped='").append(skipped)
            .append("' time='").append(duration(seconds)).append("' timestamp='").append(started)
            .append("'>\n");
        StringBuilder page = new StringBuilder("<!doctype html><html lang='en'><meta charset='utf-8'>");
        page.append("<meta name='rtg-test-run' content='")
            .append(escape(System.getProperty("rtg.tests.runId", ""))).append("'>");
        page.append("<title>").append(escape(suite)).append("</title>")
            .append("<style>body{font:16px sans-serif;margin:2rem;max-width:1000px}table{border-collapse:collapse}")
            .append("td,th{padding:.5rem;border:1px solid #bbb;text-align:left}pre{white-space:pre-wrap}</style>")
            .append("<h1>").append(escape(suite)).append("</h1><p>").append(state).append(" | ")
            .append(started).append("</p><table><tr><th>Check group</th><th>Result</th><th>Seconds</th></tr>");
        for (Result result : results) {
            page.append("<tr><td>").append(escape(result.name)).append("</td><td>")
                .append(result.status).append("</td><td>").append(duration(result.seconds)).append("</td></tr>");
            document.append("<testcase classname='").append(escape(suite)).append("' name='")
                .append(escape(result.name)).append("' time='").append(duration(result.seconds)).append("'>");
            if (result.failure != null) {
                document.append("<failure type='").append(escape(result.failure.getClass().getName()))
                    .append("' message='").append(escape(String.valueOf(result.failure.getMessage())))
                    .append("'>").append(escape(trace(result.failure))).append("</failure>");
            }
            else if (!result.status.equals("PASS")) {
                document.append("<skipped message='").append(result.status).append("'/>");
            }

            document.append("</testcase>\n");
        }

        if (suiteError) {
            String detail = "Suite didn't complete. The process may still be running or may have stopped.";
            if (failure != null) {
                detail = trace(failure);
            }

            document.append("<testcase name='Suite execution' classname='").append(escape(suite))
                .append("'><error message='").append(state).append("'>")
                .append(escape(detail)).append("</error></testcase>\n");
        }

        page.append("</table>");
        if (failure != null) {
            page.append("<h2>Failure</h2><pre>").append(escape(trace(failure))).append("</pre>");
        }

        page.append("</html>\n");
        document.append("</testsuite>\n");
        Files.writeString(html, page);
        Files.writeString(xml, document);
    }

    private static String duration(double seconds) {

        return String.format(Locale.ROOT, "%.3f", seconds);
    }

    private static String trace(Throwable cause) {

        StringWriter text = new StringWriter();
        cause.printStackTrace(new PrintWriter(text));
        return text.toString();
    }

    private static String escape(String value) {

        StringBuilder clean = new StringBuilder();
        for (int offset = 0; offset < value.length(); ) {
            int point = value.codePointAt(offset);
            offset += Character.charCount(point);
            if (point == 9 || point == 10 || point == 13 || point >= 32 && point <= 0xd7ff
                || point >= 0xe000 && point <= 0xfffd || point >= 0x10000 && point <= 0x10ffff) {
                clean.appendCodePoint(point);
            }
            else {
                clean.append('?');
            }
        }

        return clean.toString().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static final class Result {

        private final String name;
        private String status = "NOT REACHED";
        private long started;
        private double seconds;
        private Throwable failure;

        private Result(String name) {

            this.name = name;
        }
    }
}
