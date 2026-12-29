package com.example.zip;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ZipGraphQlTests {

    @LocalServerPort
    int port;

    private String raw(String query) throws Exception {
        var answer = new Client(port).json("POST", "/graphql",
                "{\"query\":\"" + query.replace("\"", "\\\"") + "\"}");
        assertThat(answer.statusCode()).isEqualTo(200);
        return answer.body();
    }

    private String call(String query) throws Exception {
        String body = raw(query);
        assertThat(body).doesNotContain("\"errors\"");
        return body;
    }

    @Test
    void fiveQueries() throws Exception {
        assertThat(call("{ archives { id name entryCount sizeBytes } }")).contains("archive-1");
        assertThat(call("{ archive(id: 1) { name } }")).contains("archive-1");
        assertThat(call("{ entries(archiveId: 1) { name sizeBytes } }")).contains("readme.txt");
        // "UEsD" is the start of every zip file in Base64.
        assertThat(call("{ exportBase64(id: 1) }")).contains("UEsD");
        assertThat(call("{ stats { archives entries } }")).contains("entries");
    }

    @Test
    void threeMutations() throws Exception {
        String id = Client.value(call("mutation { createArchive(name: \"t\") { id } }"), "id");
        assertThat(call("mutation { addEntry(archiveId: " + id + ", name: \"a.txt\", content: \"hi\") { entryCount } }"))
                .contains("\"entryCount\":1");
        assertThat(call("mutation { deleteArchive(id: " + id + ") }")).contains("true");
    }

    @Test
    void refusesPathsThatEscapeTheArchive() throws Exception {
        assertThat(raw("mutation { addEntry(archiveId: 1, name: \"../x\", content: \"hi\") { id } }"))
                .contains("\"errors\"");
    }
}
