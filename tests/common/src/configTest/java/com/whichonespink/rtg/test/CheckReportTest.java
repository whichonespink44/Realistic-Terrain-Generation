package com.whichonespink.rtg.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;

/**
 * Checks standalone report outcomes, stopped processes and preservation of the original failure.
 */
public final class CheckReportTest {

    public static void main(String[] args) throws Exception {

        Path root = Path.of(args[0]);
        if (args.length > 1) {
            CheckReport report = report(root, List.of("First", "Second"));
            report.start("First");
            Runtime.getRuntime().halt(23);
            return;
        }

        Files.createDirectories(root);
        success(root.resolve("success"));
        failure(root.resolve("failure"));
        boundaryFailure(root.resolve("setup"), "Setup");
        boundaryFailure(root.resolve("cleanup"), "Cleanup");
        reportFailure(root.resolve("report-failure"));
        interrupted(root.resolve("interrupted"));
        System.out.println("Standalone reporting checks passed");
    }

    private static void success(Path root) throws Exception {

        CheckReport report = report(root, List.of("First", "Second"));
        report.start("First");
        report.passed();
        report.start("Second");
        report.passed();
        report.complete();
        Element xml = xml(root);
        check(xml.getAttribute("tests").equals("2"), "Named group count");
        check(xml.getAttribute("failures").equals("0") && xml.getAttribute("errors").equals("0"),
            "Completed suite is successful");
        check(Files.readString(root.resolve("index.html")).contains("PASSED"), "Readable success report");
    }

    private static void failure(Path root) throws Exception {

        CheckReport report = report(root, List.of("First", "Failure <&>", "Third"));
        report.start("First");
        report.passed();
        report.start("Failure <&>");
        AssertionError original = new AssertionError("Expected <tag> & \"quote\" 'single'" + (char) 0);
        report.failed(original);
        Element xml = xml(root);
        check(xml.getAttribute("failures").equals("1"), "Failure count");
        check(xml.getAttribute("skipped").equals("1"), "Remaining group is unreached");
        Element detail = (Element) xml.getElementsByTagName("failure").item(0);
        check(detail.getTextContent().contains("AssertionError"), "Original stack trace");
        check(detail.getAttribute("message").contains("<tag> &"), "XML escaping preserves readable message");
        String html = Files.readString(root.resolve("index.html"));
        check(html.contains("&lt;tag&gt;") && !html.contains("<tag>"), "HTML escapes failure text");
        check(html.contains("NOT REACHED"), "HTML distinguishes unreached groups");
    }

    private static void boundaryFailure(Path root, String phase) throws Exception {

        CheckReport report = report(root, List.of("Setup", "Checks", "Cleanup"));
        report.start("Setup");
        if (phase.equals("Cleanup")) {
            report.passed();
            report.start("Checks");
            report.passed();
            report.start("Cleanup");
        }

        report.failed(new IOException(phase));
        Element xml = xml(root);
        check(xml.getAttribute("failures").equals("1"), "Boundary failure is not success");
        Element failed = (Element) xml.getElementsByTagName("failure").item(0).getParentNode();
        check(failed.getAttribute("name").equals(phase), "Boundary failure identified");
    }

    private static void reportFailure(Path root) throws Exception {

        CheckReport report = report(root, List.of("First"));
        report.start("First");
        Path html = root.resolve("index.html");
        Files.delete(html);
        Files.createDirectory(html);
        Files.writeString(html.resolve("blocked"), "fixture");
        AssertionError original = new AssertionError("Original failure");
        try {
            try {
                throw original;
            }
            catch (AssertionError failure) {
                report.failed(failure);
                throw failure;
            }
        }
        catch (AssertionError observed) {
            check(observed == original, "Original failure identity retained");
            check(observed.getSuppressed().length == 1, "Reporting error attached to original failure");
        }

        Files.delete(html.resolve("blocked"));
        Files.delete(html);
    }

    private static void interrupted(Path root) throws Exception {

        success(root);
        String executable = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process child = new ProcessBuilder(executable, "-cp", System.getProperty("java.class.path"),
            CheckReportTest.class.getName(), root.toAbsolutePath().toString(), "halt")
            .redirectErrorStream(true).redirectOutput(root.resolve("child.log").toFile()).start();
        try {
            check(child.waitFor(30, TimeUnit.SECONDS), "Interrupted child exits promptly");
            check(child.exitValue() == 23, "Child stopped without report finalisation");
        }
        finally {
            if (child.isAlive()) {
                child.destroyForcibly();
            }
        }

        Element xml = xml(root);
        check(xml.getAttribute("errors").equals("1"), "Incomplete XML can't be counted as a pass");
        check(xml.getAttribute("skipped").equals("2"), "Incomplete groups are skipped in XML");
        String html = Files.readString(root.resolve("index.html"));
        check(html.contains("INCOMPLETE") && !html.contains("PASSED"), "Old successful HTML replaced");
        check(html.contains("RUNNING") && html.contains("NOT REACHED"), "Last known progress retained");
    }

    private static CheckReport report(Path root, List<String> names) throws IOException {

        return new CheckReport("Reporter contract", root.resolve("index.html"), root.resolve("TEST.xml"), names);
    }

    private static Element xml(Path root) throws Exception {

        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(root.resolve("TEST.xml").toFile()).getDocumentElement();
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
