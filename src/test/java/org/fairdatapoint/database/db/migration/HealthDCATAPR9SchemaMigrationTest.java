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
package org.fairdatapoint.database.db.migration;

import org.eclipse.rdf4j.model.Model;
import org.eclipse.rdf4j.model.Resource;
import org.eclipse.rdf4j.model.impl.LinkedHashModel;
import org.eclipse.rdf4j.model.vocabulary.DCTERMS;
import org.eclipse.rdf4j.model.vocabulary.FOAF;
import org.eclipse.rdf4j.repository.Repository;
import org.eclipse.rdf4j.repository.RepositoryConnection;
import org.eclipse.rdf4j.repository.sail.SailRepository;
import org.eclipse.rdf4j.rio.RDFFormat;
import org.eclipse.rdf4j.sail.memory.MemoryStore;
import org.fairdatapoint.BaseIntegrationTest;
import org.fairdatapoint.database.rdf.migration.production.Rdf_Migration_0006_HealthDCATAP_R9;
import org.fairdatapoint.entity.exception.RdfValidationException;
import org.fairdatapoint.service.rdf.ShaclValidator;
import org.fairdatapoint.util.RdfIOUtil;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.fairdatapoint.util.ValueFactoryHelper.i;
import static org.fairdatapoint.util.ValueFactoryHelper.l;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.core.Is.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * V0001.7 on a database with the R7 schemas. The test profile has its own schemas, so the migrations run in a
 * separate database.
 */
public class HealthDCATAPR9SchemaMigrationTest extends BaseIntegrationTest {

    private static final String DATABASE = "healthdcatap_r9_test";
    private static final String OLD_NS = "http://healthdataportal.eu/ns/health#";
    private static final String NEW_NS = "https://data.health.europa.eu/healthdcat-ap/ns/health/";

    private static final String CSVW_NS = "http://www.w3.org/ns/csvw#";
    private static final String CUSTODIAN = "http://data.europa.eu/930/custodian";

    private static final String RESOURCE = "ab3ce955-c4c5-4bbe-b295-501116d4301e";
    private static final String DATASET = "4ecfe85e-d30a-4bcf-b125-1c6fee52683b";
    private static final String CSVW = "1cbed087-6b21-4cc8-9da4-4defc56d6a8a";

    private static final String R7_DATASET_VERSION = "e8b4d6a2-1c7f-4a9e-b3d5-2f6c8a1e9b47";
    private static final String R7_CSVW_VERSION = "b6f4f592-9338-4387-a53f-9a6e3f546620";
    private static final String EDITED_VERSION = "00000000-0000-0000-0000-000000000001";
    private static final String DRAFT_VERSION = "00000000-0000-0000-0000-000000000002";

    private static final String COPY_VERSION = """
            INSERT INTO metadata_schema_version
            SELECT ?::uuid, metadata_schema_id, uuid, ?, name, description, definition || ?, target_classes, type,
                   origin, imported_from, ?::metadata_schema_state, published, abstract, suggested_resource_name,
                   suggested_url_prefix, NOW(), NOW()
            FROM metadata_schema_version WHERE uuid = ?::uuid
            """;

    @Value("${spring.datasource.url}")
    private String url;

    @Value("${spring.datasource.username}")
    private String username;

    @Value("${spring.datasource.password}")
    private String password;

    private JdbcTemplate server;

    private JdbcTemplate jdbc;

    private void migrate(String target) {
        Flyway.configure()
                .dataSource(jdbc.getDataSource())
                .locations("classpath:dev/db/migration", "classpath:db/migration")
                .target(target)
                .load()
                .migrate();
    }

    @BeforeEach
    public void setup() {
        server = new JdbcTemplate(new DriverManagerDataSource(url, username, password));
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                url.replaceFirst("/[^/?]+(\\?|$)", "/" + DATABASE + "$1"), username, password));
        server.execute("DROP DATABASE IF EXISTS " + DATABASE);
        server.execute("CREATE DATABASE " + DATABASE);
        migrate("1.6");
    }

    @AfterEach
    public void cleanup() {
        server.execute("DROP DATABASE IF EXISTS " + DATABASE);
    }

    private Map<String, Object> latest(String schema) {
        return jdbc.queryForMap("""
                SELECT uuid::text, version, previous_version_id::text AS previous, definition
                FROM metadata_schema_version WHERE metadata_schema_id = ?::uuid AND state = 'LATEST'
                """, schema);
    }

    private String state(String version) {
        return jdbc.queryForObject("SELECT state::text FROM metadata_schema_version WHERE uuid = ?::uuid",
                String.class, version);
    }

    private List<String> extendedSchemas(Object version) {
        return jdbc.queryForList("""
                SELECT extended_metadata_schema_id::text FROM metadata_schema_extension
                WHERE metadata_schema_version_id = ?::uuid
                """, String.class, version);
    }

    private Model shapes(String schema) {
        final Model shapes = new LinkedHashModel(RdfIOUtil.read((String) latest(RESOURCE).get("definition"), ""));
        shapes.addAll(RdfIOUtil.read((String) latest(schema).get("definition"), ""));
        return shapes;
    }

    private Model record(String iri, boolean migrated) throws Exception {
        final Repository main = new SailRepository(new MemoryStore());
        final Repository drafts = new SailRepository(new MemoryStore());
        try (RepositoryConnection conn = main.getConnection();
             InputStream data = Rdf_Migration_0006_HealthDCATAP_R9.class
                     .getResourceAsStream("healthdcatap-r7.trig")) {
            conn.add(data, "", RDFFormat.TRIG);
            if (migrated) {
                new Rdf_Migration_0006_HealthDCATAP_R9(main, drafts).runMigration();
            }
            final Model model = new LinkedHashModel();
            conn.getStatements(null, null, null, i(iri)).forEach(st ->
                    model.add(st.getSubject(), st.getPredicate(), st.getObject()));
            return model;
        }
        finally {
            main.shutDown();
            drafts.shutDown();
        }
    }

    private void validate(String schema, Model data) {
        new ShaclValidator().validate(shapes(schema), data, "http://localhost:8088/record");
    }

    private List<String> violatedPaths(String schema, Model data) {
        final RdfValidationException exception =
                assertThrows(RdfValidationException.class, () -> validate(schema, data));
        return exception.getModel().filter(null, i("http://www.w3.org/ns/shacl#resultPath"), null).objects()
                .stream().map(path -> path.stringValue()).sorted().distinct().toList();
    }

    @Test
    public void r7SchemasBecomeLegacyAndR9SchemasLatest() {
        // WHEN:
        migrate("1.7");

        // THEN:
        for (String schema : List.of(RESOURCE, DATASET, CSVW)) {
            final Map<String, Object> latest = latest(schema);
            final String definition = (String) latest.get("definition");
            assertThat(latest.get("version"), is("2.0.0"));
            assertThat(state((String) latest.get("previous")), is("LEGACY"));
            assertThat(definition.contains(OLD_NS), is(false));
            assertThat(definition.contains("R7"), is(false));
            assertThat(definition.contains("release-7"), is(false));
        }
        assertThat(latest(DATASET).get("previous"), is(R7_DATASET_VERSION));
        assertThat(extendedSchemas(latest(DATASET).get("uuid")), is(List.of(RESOURCE)));
        assertThat(extendedSchemas(latest(CSVW).get("uuid")), is(List.of(RESOURCE)));
    }

    @Test
    public void relationAndSearchFilterUseTheNewNamespace() {
        // WHEN:
        migrate("1.7");

        // THEN:
        assertThat(jdbc.queryForObject("SELECT relation_uri FROM resource_definition_child "
                + "WHERE title = 'Data Dictionary'", String.class), is(NEW_NS + "hasVariables"));
        assertThat(jdbc.queryForObject("SELECT predicate FROM settings_search_filter "
                + "WHERE label = 'Health Category'", String.class), is(NEW_NS + "healthCategory"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM resource_definition_child "
                + "WHERE relation_uri LIKE 'http://www.w3.org/ns/dcat#%'", Integer.class), is(2));
    }

    @Test
    public void latestVersionIsFoundAfterEditsInTheFdp() {
        // GIVEN: a Dataset schema released in the UI and an unreleased draft of the CSVW schema
        jdbc.update(COPY_VERSION, EDITED_VERSION, "2.3.0", "# edited", "LATEST", R7_DATASET_VERSION);
        jdbc.update("UPDATE metadata_schema_version SET state = 'LEGACY' WHERE uuid = ?::uuid", R7_DATASET_VERSION);
        jdbc.update("INSERT INTO metadata_schema_extension VALUES (gen_random_uuid(), ?::uuid, ?::uuid, 0)",
                EDITED_VERSION, RESOURCE);
        jdbc.update(COPY_VERSION, DRAFT_VERSION, null, "# draft", "DRAFT", R7_CSVW_VERSION);

        // WHEN:
        migrate("1.7");

        // THEN: the new version follows the edited one, which is kept
        final Map<String, Object> dataset = latest(DATASET);
        assertThat(dataset.get("version"), is("3.0.0"));
        assertThat(dataset.get("previous"), is(EDITED_VERSION));
        assertThat(state(EDITED_VERSION), is("LEGACY"));
        assertThat(extendedSchemas(dataset.get("uuid")), is(List.of(RESOURCE)));
        // AND: the draft follows the new version
        assertThat(state(DRAFT_VERSION), is("DRAFT"));
        assertThat(jdbc.queryForObject("SELECT previous_version_id::text FROM metadata_schema_version "
                + "WHERE uuid = ?::uuid", String.class, DRAFT_VERSION), is(latest(CSVW).get("uuid")));
    }

    @Test
    public void migratedR7RecordsPassTheR9Schemas() throws Exception {
        // GIVEN: the records are valid under R7
        validate(DATASET, record("http://localhost:8088/dataset/r7", false));
        validate(CSVW, record("http://localhost:8088/csvw/r7", false));

        // WHEN:
        migrate("1.7");

        // THEN: they are valid under R9 once the stores are migrated, and only then
        validate(DATASET, record("http://localhost:8088/dataset/r7", true));
        validate(CSVW, record("http://localhost:8088/csvw/r7", true));
        assertThat(violatedPaths(DATASET, record("http://localhost:8088/dataset/r7", false)),
                is(List.of(CUSTODIAN, NEW_NS + "hasStructuredData", NEW_NS + "hdab", NEW_NS + "healthCategory")));
        assertThat(violatedPaths(CSVW, record("http://localhost:8088/csvw/r7", false)).contains(CSVW_NS + "title"),
                is(true));
    }

    @Test
    public void r9RulesForCustodianAndCoordinatorAreChecked() throws Exception {
        // GIVEN:
        migrate("1.7");
        final String dataset = "http://localhost:8088/dataset/r7";

        // WHEN: the custodian has no flag
        final Model withoutFlag = record(dataset, true);
        withoutFlag.remove(null, i(NEW_NS + "trustedHealthDataHolder"), null);
        // AND: the flag is not a boolean
        final Model textFlag = new LinkedHashModel(withoutFlag);
        textFlag.add(i("http://example.org/custodian"), i(NEW_NS + "trustedHealthDataHolder"), l("no"));
        // AND: the optional coordinator is an agent with and without a contact point
        final Model coordinator = record(dataset, true);
        coordinator.add(i(dataset), i(NEW_NS + "hdabCoordinator"), i("http://example.org/hdab"));
        final Model noContact = record(dataset, true);
        noContact.add(i(dataset), i(NEW_NS + "hdabCoordinator"), i("http://example.org/coordinator"));
        noContact.add(i("http://example.org/coordinator"), FOAF.NAME, l("Example coordinator"));

        // THEN:
        assertThat(violatedPaths(DATASET, withoutFlag), is(List.of(CUSTODIAN)));
        assertThat(violatedPaths(DATASET, textFlag), is(List.of(CUSTODIAN)));
        validate(DATASET, coordinator);
        assertThat(violatedPaths(DATASET, noContact), is(List.of(NEW_NS + "hdabCoordinator")));
    }

    @Test
    public void r9RulesForTheDataDictionaryAreChecked() throws Exception {
        // GIVEN:
        migrate("1.7");
        final String csvw = "http://localhost:8088/csvw/r7";

        // WHEN: the table group has no title
        final Model untitled = record(csvw, true);
        untitled.remove(i(csvw), DCTERMS.TITLE, null);
        // AND: a column has two names
        final Model twoNames = record(csvw, true);
        final Resource column = twoNames.filter(null, i(CSVW_NS + "name"), null).subjects().iterator().next();
        twoNames.add(column, i(CSVW_NS + "name"), l("participant"));

        // THEN:
        assertThat(violatedPaths(CSVW, untitled), is(List.of(DCTERMS.TITLE.stringValue())));
        assertThat(violatedPaths(CSVW, twoNames).contains(CSVW_NS + "name"), is(true));
    }
}
