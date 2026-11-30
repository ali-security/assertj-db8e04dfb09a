/*
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on
 * an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations under the License.
 *
 * Copyright 2012-2024 the original author or authors.
 */
package org.assertj.core.util.xml;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Locale.ENGLISH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.util.xml.XmlStringPrettyFormatter.xmlPrettyFormat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.xml.sax.SAXParseException;

/**
 * Tests for <code>{@link XmlStringPrettyFormatter#xmlPrettyFormat(String)}</code>.
 * 
 * @author Joel Costigliola
 */
class XmlStringPrettyFormatter_prettyFormat_Test {

  private static final String SECRET = "XXE_SECRET_MARKER";

  private final BigDecimal javaVersion = new BigDecimal(System.getProperty("java.specification.version"));
  private String expected_formatted_xml;

  @TempDir
  Path tempDir;

  @BeforeEach
  public void before() {
    // Set locale to be able to check exception message in English.
    Locale.setDefault(ENGLISH);
    if (javaVersion.compareTo(new BigDecimal("9")) >= 0) {
      expected_formatted_xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss version=\"2.0\">\n"
                               + "    <channel>\n"
                               + "        <title>Java Tutorials and Examples 1</title>\n"
                               + "        <language>en-us</language>\n"
                               + "    </channel>\n"
                               + "</rss>\n";
    } else {
      expected_formatted_xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                               + "<rss version=\"2.0\">\n"
                               + "    <channel>\n"
                               + "        <title>Java Tutorials and Examples 1</title>\n"
                               + "        <language>en-us</language>\n"
                               + "    </channel>\n"
                               + "</rss>\n";
    }
  }

  @Test
  void should_format_xml_string_prettily() {
    String xmlString = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss version=\"2.0\"><channel><title>Java Tutorials and Examples 1</title><language>en-us</language></channel></rss>";
    assertThat(xmlPrettyFormat(xmlString)).isEqualTo(expected_formatted_xml);
  }

  @Test
  void should_format_xml_string_without_xml_declaration_prettily() {
    String xmlString = "<rss version=\"2.0\"><channel><title>Java Tutorials and Examples 1</title><language>en-us</language></channel></rss>";
    if (javaVersion.compareTo(new BigDecimal("9")) >= 0) {
      assertThat(xmlPrettyFormat(xmlString)).isEqualTo(expected_formatted_xml.substring("<?xml version='1.0' encoding='UTF-8'?>".length()));
    } else {
      assertThat(xmlPrettyFormat(xmlString)).isEqualTo(expected_formatted_xml.substring("<?xml version='1.0' encoding='UTF-8'?>\n".length()));
    }
  }

  @Test
  void should_format_xml_string_with_space_and_newline_prettily() {
    String xmlString = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss version=\"2.0\"><channel>  <title>Java Tutorials and Examples 1</title>  \n\n<language>en-us</language>  </channel></rss>";
    assertThat(xmlPrettyFormat(xmlString)).isEqualTo(expected_formatted_xml);
  }

  @Test
  void should_throw_error_when_xml_string_is_null() {
    assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(() -> xmlPrettyFormat(null))
                                                             .withMessageStartingWith("Expecting XML String not to be null");
  }

  @Test
  void should_throw_error_when_xml_string_is_not_valid() {
    String xmlString = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss version=\"2.0\"><channel><title>Java Tutorials and Examples 1</title><language>en-us</language></chnel></rss>";
    try {
      xmlPrettyFormat(xmlString);
    } catch (Exception e) {
      assertThat(e).isInstanceOf(RuntimeException.class).hasMessageStartingWith("Unable to format XML string");
      assertThat(e).hasRootCauseInstanceOf(SAXParseException.class);
      assertThat(e.getCause()).hasMessageContaining(
                                                    "The element type \"channel\" must be terminated by the matching end-tag \"</channel>\"");
    }
  }

  @Test
  void should_format_xml_string_with_internal_doctype_subset_and_internal_entity() {
    String xmlString = "<?xml version=\"1.0\"?><!DOCTYPE root [<!ENTITY name \"assertj\">]><root>&name;</root>";
    assertThat(xmlPrettyFormat(xmlString)).contains("<root>assertj</root>");
  }

  @Test
  void should_format_xml_string_with_doctype_declaration() {
    String xmlString = "<!DOCTYPE root><root><child>value</child></root>";
    assertThat(xmlPrettyFormat(xmlString)).contains("<root>")
                                          .contains("<child>value</child>")
                                          .contains("</root>");
  }

  // SECRET_URI is replaced by the URI of a file containing SECRET, DTD_URI by the URI of a file containing the given DTD.
  static Stream<Arguments> xxe_payloads() {
    // classic exfiltration DTD: defines the "secret" general entity with the content of the secret file
    String exfiltrationDtd = "<!ENTITY % file SYSTEM \"SECRET_URI\">\n"
                             + "<!ENTITY % def \"<!ENTITY secret '%file;'>\">\n"
                             + "%def;\n";
    // error-based exfiltration DTD: leaks the content of the secret file in the error message
    String errorBasedDtd = "<!ENTITY % file SYSTEM \"SECRET_URI\">\n"
                           + "<!ENTITY % eval \"<!ENTITY &#x25; error SYSTEM 'file:///nonexistent/%file;'>\">\n"
                           + "%eval;\n"
                           + "%error;\n";
    return Stream.of(arguments("external general entity",
                               "",
                               "<?xml version=\"1.0\"?>\n"
                                   + "<!DOCTYPE root [\n"
                                   + "  <!ENTITY xxe SYSTEM \"SECRET_URI\">\n"
                                   + "]>\n"
                                   + "<root>&xxe;</root>"),
                     arguments("external parameter entity",
                               exfiltrationDtd,
                               "<?xml version=\"1.0\"?>\n"
                                   + "<!DOCTYPE root [\n"
                                   + "  <!ENTITY % xxe SYSTEM \"DTD_URI\">\n"
                                   + "  %xxe;\n"
                                   + "]>\n"
                                   + "<root>&secret;</root>"),
                     arguments("external DTD subset",
                               exfiltrationDtd,
                               "<?xml version=\"1.0\"?>\n"
                                   + "<!DOCTYPE root SYSTEM \"DTD_URI\">\n"
                                   + "<root>&secret;</root>"),
                     arguments("error-based exfiltration through external parameter entity",
                               errorBasedDtd,
                               "<?xml version=\"1.0\"?>\n"
                                   + "<!DOCTYPE root [\n"
                                   + "  <!ENTITY % xxe SYSTEM \"DTD_URI\">\n"
                                   + "  %xxe;\n"
                                   + "]>\n"
                                   + "<root>foo</root>"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("xxe_payloads")
  void should_not_resolve_external_entities(String vector, String dtd, String payload) throws IOException {
    // GIVEN
    Path secretFile = Files.write(tempDir.resolve("secret.txt"), SECRET.getBytes(UTF_8));
    String secretUri = secretFile.toUri().toString();
    Path dtdFile = Files.write(tempDir.resolve("external.dtd"), dtd.replace("SECRET_URI", secretUri).getBytes(UTF_8));
    String xmlString = payload.replace("SECRET_URI", secretUri).replace("DTD_URI", dtdFile.toUri().toString());
    // WHEN
    String result = formattedXmlOrErrorMessages(xmlString);
    // THEN
    assertThat(result).doesNotContain(SECRET);
  }

  @Test
  void should_not_fetch_external_entities_over_the_network() throws Exception {
    try (ServerSocket server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))) {
      // GIVEN
      AtomicInteger connections = new AtomicInteger();
      Thread httpServer = new Thread(() -> serveSecret(server, connections));
      httpServer.setDaemon(true);
      httpServer.start();
      String xmlString = "<?xml version=\"1.0\"?>\n"
                         + "<!DOCTYPE root [\n"
                         + "  <!ENTITY xxe SYSTEM \"http://127.0.0.1:" + server.getLocalPort() + "/secret\">\n"
                         + "]>\n"
                         + "<root>&xxe;</root>";
      // WHEN
      String result = formattedXmlOrErrorMessages(xmlString);
      // THEN
      assertThat(result).doesNotContain(SECRET);
      assertThat(connections).hasValue(0);
    }
  }

  private static void serveSecret(ServerSocket server, AtomicInteger connections) {
    while (!server.isClosed()) {
      try (Socket socket = server.accept()) {
        connections.incrementAndGet();
        BufferedReader request = new BufferedReader(new InputStreamReader(socket.getInputStream(), UTF_8));
        String line = request.readLine();
        while (line != null && !line.isEmpty()) {
          line = request.readLine();
        }
        OutputStream response = socket.getOutputStream();
        response.write(("HTTP/1.0 200 OK\r\nContent-Type: text/plain\r\nContent-Length: " + SECRET.length() + "\r\n\r\n"
                        + SECRET).getBytes(UTF_8));
        response.flush();
      } catch (IOException e) {
        return;
      }
    }
  }

  // returns the formatted XML, or the messages of the whole cause chain when formatting fails, since error-based XXE
  // leaks the external content in exception messages.
  private static String formattedXmlOrErrorMessages(String xmlString) {
    try {
      return xmlPrettyFormat(xmlString);
    } catch (RuntimeException e) {
      StringBuilder messages = new StringBuilder();
      for (Throwable throwable = e; throwable != null; throwable = throwable.getCause()) {
        messages.append(throwable).append(System.lineSeparator());
      }
      return messages.toString();
    }
  }

}
