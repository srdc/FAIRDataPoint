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
package org.fairdatapoint.acceptance.metadata.dataset;

import org.eclipse.rdf4j.model.IRI;
import org.eclipse.rdf4j.model.Resource;
import org.eclipse.rdf4j.model.Statement;
import org.eclipse.rdf4j.model.vocabulary.LDP;
import org.fairdatapoint.WebIntegrationTest;
import org.fairdatapoint.database.rdf.repository.RepositoryMode;
import org.fairdatapoint.database.rdf.repository.generic.GenericMetadataRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;

import java.net.URI;
import java.util.List;
import java.util.regex.Pattern;

import static org.fairdatapoint.util.ValueFactoryHelper.i;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.core.Is.is;
import static org.hamcrest.core.IsEqual.equalTo;

/**
 * B2: a dataset's GET body sent back with PUT must not store the child lists (LDP containers such as
 * {@code <persistentUrl>/distribution/}) that the FDP only adds when serving the record.
 */
@DisplayName("PUT /dataset/:datasetId with its own GET body")
public class Detail_PUT_GetBody extends WebIntegrationTest {

    private static final URI URL = URI.create("/dataset/dataset-1");

    @Autowired
    @Qualifier("persistentUrl")
    private String persistentUrl;

    @Autowired
    @Qualifier("genericMetadataRepository")
    private GenericMetadataRepository metadataRepository;

    private String get(String mediaType) {
        final RequestEntity<Void> request = RequestEntity.get(URL)
                .header(HttpHeaders.AUTHORIZATION, ADMIN_TOKEN)
                .header(HttpHeaders.ACCEPT, mediaType)
                .build();
        final ResponseEntity<String> result = client.exchange(request, String.class);
        assertThat(result.getStatusCode(), is(equalTo(HttpStatus.OK)));
        return result.getBody();
    }

    private void put(String body, String mediaType) {
        final RequestEntity<String> request = RequestEntity.put(URL)
                .header(HttpHeaders.AUTHORIZATION, ADMIN_TOKEN)
                .header(HttpHeaders.CONTENT_TYPE, mediaType)
                .header(HttpHeaders.ACCEPT, "text/turtle")
                .body(body);
        final ResponseEntity<String> result = client.exchange(request, String.class);
        assertThat(result.getBody(), result.getStatusCode(), is(equalTo(HttpStatus.OK)));
    }

    /** Statements stored for the dataset that describe a child list (by IRI form or by LDP vocabulary). */
    private List<Statement> storedContainerStatements() throws Exception {
        final IRI dataset = i(persistentUrl + "/dataset/dataset-1");
        final List<Statement> stored = metadataRepository.find(dataset, RepositoryMode.COMBINED);
        assertThat("the dataset is stored", stored, not(empty()));
        return stored.stream()
                .filter(st -> isContainerIri(st.getSubject())
                        || st.getPredicate().getNamespace().equals(LDP.NAMESPACE)
                        || LDP.DIRECT_CONTAINER.equals(st.getObject()))
                .toList();
    }

    private boolean isContainerIri(Resource subject) {
        return subject.isIRI() && subject.stringValue().matches(Pattern.quote(persistentUrl) + "/[^/]+/");
    }

    private void roundTrip(String mediaType) throws Exception {
        // GIVEN: the dataset as served, with its child list
        final String body = get(mediaType);
        assertThat(body, containsString(persistentUrl + "/distribution/"));

        // WHEN: it is sent back unchanged
        put(body, mediaType);

        // THEN: no child list was stored
        assertThat(storedContainerStatements(), is(empty()));
    }

    @Test
    @DisplayName("Turtle: no <persistentUrl>/<prefix>/ child list is stored")
    public void turtle() throws Exception {
        roundTrip("text/turtle");
    }

    @Test
    @DisplayName("JSON-LD (record in a named graph): no child list is stored")
    public void jsonLd() throws Exception {
        roundTrip("application/ld+json");
    }

    @Test
    @DisplayName("Child lists under another base IRI (e.g. persistent URL changed since the GET) are not stored")
    public void containersUnderAnotherBase() throws Exception {
        // GIVEN: the GET body, with the child-list IRIs of another FDP base URL
        final String body = get("text/turtle")
                .replace("<" + persistentUrl + "/distribution/>", "<https://old.fdp.example.org/api/distribution/>");
        assertThat(body, containsString("<https://old.fdp.example.org/api/distribution/>"));

        // WHEN:
        put(body, "text/turtle");

        // THEN:
        assertThat(storedContainerStatements(), is(empty()));
    }
}
