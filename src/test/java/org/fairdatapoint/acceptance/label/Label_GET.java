/**
 * The MIT License
 * Copyright © 2016-2024 FAIR Data Team
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package org.fairdatapoint.acceptance.label;

import com.sun.net.httpserver.HttpServer;
import org.fairdatapoint.WebIntegrationTest;
import org.fairdatapoint.api.dto.label.LabelDTO;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.core.Is.is;
import static org.hamcrest.core.IsEqual.equalTo;
import static org.hamcrest.core.IsNull.nullValue;

/**
 * GET /label?iri=…: "no label known" is a normal answer (204, no body), not an error; a value that is not an IRI is
 * a bad request (400). The IRIs point to a local HTTP server, so the tests need no internet access.
 */
@DisplayName("GET /label")
public class Label_GET extends WebIntegrationTest {

    private static HttpServer server;

    private static String base;

    @BeforeAll
    public static void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        serve("/labelled", 200, "text/turtle",
                "<" + base + "/labelled> <http://www.w3.org/2000/01/rdf-schema#label> \"Labelled thing\"@en .");
        serve("/pref-labelled", 200, "text/turtle",
                "<" + base + "/pref-labelled> <http://www.w3.org/2004/02/skos/core#prefLabel> \"Preferred\"@en ;"
                        + " <http://www.w3.org/2000/01/rdf-schema#label> \"Other\"@en .");
        serve("/unlabelled", 200, "text/turtle",
                "<" + base + "/unlabelled> <http://purl.org/dc/terms/identifier> \"x\" .");
        serve("/html", 200, "text/html", "<!DOCTYPE html><html><body>Contact us</body></html>");
        serve("/missing", 404, "text/plain", "Not found");
        server.start();
    }

    @AfterAll
    public static void stopServer() {
        server.stop(0);
    }

    private static void serve(String path, int status, String contentType, String body) {
        server.createContext(path, exchange -> {
            final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", contentType);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
    }

    private static URI url(String iri) {
        return URI.create("/label?iri=" + URLEncoder.encode(iri, StandardCharsets.UTF_8));
    }

    private ResponseEntity<LabelDTO> getLabel(String iri) {
        return client.exchange(RequestEntity.get(url(iri)).build(), LabelDTO.class);
    }

    private ResponseEntity<String> getRaw(URI uri) {
        return client.exchange(RequestEntity.get(uri).build(), String.class);
    }

    @Test
    @DisplayName("HTTP 200: the label of the IRI's RDF document")
    public void res200_label() {
        final ResponseEntity<LabelDTO> result = getLabel(base + "/labelled");

        assertThat(result.getStatusCode(), is(equalTo(HttpStatus.OK)));
        assertThat(result.getBody().getLabel(), is(equalTo("Labelled thing")));
        assertThat(result.getBody().getLang(), is(equalTo("en")));
    }

    @Test
    @DisplayName("HTTP 200: skos:prefLabel is preferred to rdfs:label (unchanged)")
    public void res200_prefLabel() {
        final ResponseEntity<LabelDTO> result = getLabel(base + "/pref-labelled");

        assertThat(result.getStatusCode(), is(equalTo(HttpStatus.OK)));
        assertThat(result.getBody().getLabel(), is(equalTo("Preferred")));
    }

    @Test
    @DisplayName("HTTP 204: RDF document without a label")
    public void res204_noLabelInDocument() {
        final ResponseEntity<String> result = getRaw(url(base + "/unlabelled"));

        assertThat(result.getStatusCode(), is(equalTo(HttpStatus.NO_CONTENT)));
        assertThat(result.getBody(), is(nullValue()));
    }

    @Test
    @DisplayName("HTTP 204: no RDF behind the IRI (an HTML page)")
    public void res204_notRdf() {
        final ResponseEntity<String> result = getRaw(url(base + "/html"));

        assertThat(result.getStatusCode(), is(equalTo(HttpStatus.NO_CONTENT)));
        assertThat(result.getBody(), is(nullValue()));
    }

    @Test
    @DisplayName("HTTP 204: the IRI's server answers 404")
    public void res204_remoteNotFound() {
        final ResponseEntity<String> result = getRaw(url(base + "/missing"));

        assertThat(result.getStatusCode(), is(equalTo(HttpStatus.NO_CONTENT)));
        assertThat(result.getBody(), is(nullValue()));
    }

    @Test
    @DisplayName("HTTP 204: the IRI's server cannot be reached")
    public void res204_unreachable() throws IOException {
        final int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        final ResponseEntity<String> result = getRaw(url("http://127.0.0.1:" + closedPort + "/thing"));

        assertThat(result.getStatusCode(), is(equalTo(HttpStatus.NO_CONTENT)));
        assertThat(result.getBody(), is(nullValue()));
    }

    @Test
    @DisplayName("HTTP 204: an IRI with a scheme that cannot be fetched (mailto)")
    public void res204_mailto() {
        final ResponseEntity<String> result = getRaw(url("mailto:someone@example.org"));

        assertThat(result.getStatusCode(), is(equalTo(HttpStatus.NO_CONTENT)));
    }

    @Test
    @DisplayName("HTTP 400: the value is not an IRI")
    public void res400_notAnIri() {
        final ResponseEntity<String> result = getRaw(url("not an iri"));

        assertThat(result.getStatusCode(), is(equalTo(HttpStatus.BAD_REQUEST)));
    }

    @Test
    @DisplayName("HTTP 400: a relative reference is not an IRI")
    public void res400_relative() {
        final ResponseEntity<String> result = getRaw(url("catalog/123"));

        assertThat(result.getStatusCode(), is(equalTo(HttpStatus.BAD_REQUEST)));
    }

    @Test
    @DisplayName("HTTP 400: iri missing")
    public void res400_missingIri() {
        final ResponseEntity<String> result = getRaw(URI.create("/label"));

        assertThat(result.getStatusCode(), is(equalTo(HttpStatus.BAD_REQUEST)));
    }
}
