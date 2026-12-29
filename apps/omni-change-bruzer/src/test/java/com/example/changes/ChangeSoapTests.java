package com.example.changes;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ChangeSoapTests {

    @LocalServerPort
    int port;

    private java.net.http.HttpResponse<String> soap(String payload) throws Exception {
        return new Client(port).send("POST", "/services", "text/xml; charset=utf-8",
                "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                        + "xmlns:c=\"http://example.com/changes\"><soapenv:Body>" + payload
                        + "</soapenv:Body></soapenv:Envelope>");
    }

    @Test
    void wsdlListsEveryOperation() throws Exception {
        assertThat(new Client(port).get("/services/changes.wsdl").body())
                .contains("CreateChange", "GetChange", "ListChanges", "ApproveChange", "DeleteChange");
    }

    @Test
    void allFiveOperations() throws Exception {
        var created = soap("<c:CreateChangeRequest><c:title>Upgrade</c:title><c:system>billing</c:system>"
                + "</c:CreateChangeRequest>");
        assertThat(created.statusCode()).isEqualTo(200);
        String id = created.body().replaceAll("(?s).*<(?:\\w+:)?id>(\\d+)<.*", "$1");
        assertThat(soap("<c:GetChangeRequest><c:id>" + id + "</c:id></c:GetChangeRequest>").body())
                .contains("Upgrade", "OPEN");
        assertThat(soap("<c:ListChangesRequest><c:system>billing</c:system></c:ListChangesRequest>").body())
                .contains("billing").doesNotContain(">search<");
        assertThat(soap("<c:ApproveChangeRequest><c:id>" + id + "</c:id></c:ApproveChangeRequest>").body())
                .contains("APPROVED");
        assertThat(soap("<c:DeleteChangeRequest><c:id>" + id + "</c:id></c:DeleteChangeRequest>").body())
                .contains("true");
    }

    @Test
    void faultsForAnUnknownChange() throws Exception {
        var answer = soap("<c:GetChangeRequest><c:id>999999</c:id></c:GetChangeRequest>");
        assertThat(answer.statusCode()).isEqualTo(500);
        assertThat(answer.body()).contains("Fault", "No change with id");
    }

    @Test
    void faultsForARequestThatBreaksTheSchema() throws Exception {
        var answer = soap("<c:GetChangeRequest><c:id>abc</c:id></c:GetChangeRequest>");
        assertThat(answer.statusCode()).isEqualTo(500);
        assertThat(answer.body()).contains("Fault");
    }

    @Test
    void refusesDoctypes() throws Exception {
        var answer = new Client(port).send("POST", "/services", "text/xml",
                "<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/hosts\">]><a>&x;</a>");
        assertThat(answer.statusCode()).isNotEqualTo(200);
        assertThat(answer.body()).doesNotContain("localhost");
    }
}
