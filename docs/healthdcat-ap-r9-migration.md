# HealthDCAT-AP R7 to R9: migrating the stored records

The R9 schemas only accept the R9 terms, so the stored records have to change together with the schemas. Both happen
at the first start of the new version:

| What | How | Runs |
| --- | --- | --- |
| Schemas, Data Dictionary relation, search filter (PostgreSQL) | Flyway, `dev/db/migration/V0001.7__dev-healthdcatap-r9-rules.sql` | when `dev/db/migration` is in `spring.flyway.locations` |
| Records (main and drafts triple store) | `Rdf_Migration_0006_HealthDCATAP_R9` | in the `production` profile, logged in MongoDB |

If the RDF migration fails, the FDP does not start, and the migration runs again at the next start.

The migration runs [`healthdcatap-r9.sparql`](../src/main/resources/org/fairdatapoint/database/rdf/migration/production/healthdcatap-r9.sparql)
on both stores. It changes, in every named graph and in every position of a triple:

| From | To |
| --- | --- |
| `http://healthdataportal.eu/ns/health#` | `https://data.health.europa.eu/healthdcat-ap/ns/health/` |
| `csvw:titles` | `csvw:title` |
| `https://hdeu-dcat.acceptance.data.health.europa.eu/` | `https://hdeu-dcat.data.health.europa.eu/` |
| `http://13.81.34.152:1101/` | `https://hdeu-dcat.data.health.europa.eu/` |

Each `geodcatap:custodian` without `healthdcatap:trustedHealthDataHolder` gets the value `false`. Set it to `true` in
the FDP only after a formal designation under Article 72 of Regulation (EU) 2025/327. Record addresses stay the same.

## Before the upgrade

1. Stop the FDP and back up both triple stores, PostgreSQL and MongoDB.
2. Export schemas that were edited in the FDP. They are kept as legacy versions, but the new version does not contain
   the edits.
3. Look for own columns, links and saved queries with the old namespace. They are not changed:

   ```sql
   SELECT 'column' AS kind, title FROM resource_definition_child_metadata WHERE property_uri LIKE 'http://healthdataportal.eu/%'
   UNION ALL SELECT 'link', title FROM resource_definition_link WHERE property_uri LIKE 'http://healthdataportal.eu/%'
   UNION ALL SELECT 'query', name FROM search_saved_query
   WHERE CONCAT(var_prefixes, var_graph_pattern, var_ordering) LIKE '%healthdataportal.eu%';
   ```

## Running it offline

Needed when the FDP does not run in the `production` profile. The file can be run again at any time; a second run
changes nothing, also when the FDP runs the migration afterwards.

**Native store** (`FDP_TRIPLE_STORE_TYPE=2`): stop the FDP and use the console of the
[RDF4J SDK](https://rdf4j.org/download/), in the version of `rdf4j` in `pom.xml`. The directories are
`FDP_TRIPLE_STORE_DIR` and `FDP_DRAFT_TRIPLE_STORE_DIR`:

```bash
mkdir -p r9/repositories
cp -r "$FDP_TRIPLE_STORE_DIR" r9/repositories/main
cp -r "$FDP_DRAFT_TRIPLE_STORE_DIR" r9/repositories/drafts
cp healthdcatap-r9.sparql r9/
for store in main drafts; do
cat > r9/repositories/$store/config.ttl <<EOF
@prefix config: <tag:rdf4j.org,2023:config/> .
[] a config:Repository ;
  config:rep.id "$store" ;
  config:rep.impl [ config:rep.type "openrdf:SailRepository" ;
    config:sail.impl [ config:sail.type "openrdf:NativeStore" ] ] .
EOF
done
cd r9 && console.sh -d .
```

In the console:

```
open main
sparql INFILE="healthdcatap-r9.sparql"
close
open drafts
sparql INFILE="healthdcatap-r9.sparql"
close
exit
```

Copy both directories back (without `config.ttl`), keep their owner, and start the FDP.

**GraphDB, AllegroGraph, Blazegraph**: run the content of the file as a SPARQL update in the web interface, once in the
main and once in the drafts repository.

**In-memory store**: nothing to migrate.

Check both stores afterwards; the result has to be 0:

```sparql
SELECT (COUNT(*) AS ?old) WHERE {
  GRAPH ?g { ?s ?p ?o }
  FILTER(REGEX(CONCAT(STR(?s), " ", STR(?p), " ", IF(isIRI(?o), STR(?o), "")),
    "http://healthdataportal\\.eu/ns/health#|csvw#titles|hdeu-dcat\\.acceptance|13\\.81\\.34\\.152"))
}
```
