package com.example.changes;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.springframework.ws.server.endpoint.annotation.Endpoint;
import org.springframework.ws.server.endpoint.annotation.PayloadRoot;
import org.springframework.ws.server.endpoint.annotation.RequestPayload;
import org.springframework.ws.server.endpoint.annotation.ResponsePayload;
import org.springframework.ws.soap.server.endpoint.annotation.FaultCode;
import org.springframework.ws.soap.server.endpoint.annotation.SoapFault;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** Browses and approves change requests. */
@Endpoint
public class ChangeEndpoint {

    static final String NAMESPACE = "http://example.com/changes";

    @SoapFault(faultCode = FaultCode.CLIENT)
    static class UnknownChange extends RuntimeException {
        UnknownChange(long id) {
            super("No change with id " + id);
        }
    }

    private record Change(long id, String title, String system, String status) {
    }

    private final Map<Long, Change> changes = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();

    ChangeEndpoint() {
        for (int i = 1; i <= 20; i++) {
            add("Change " + i, i % 2 == 0 ? "billing" : "search");
        }
    }

    @PayloadRoot(namespace = NAMESPACE, localPart = "CreateChangeRequest")
    @ResponsePayload
    public Element create(@RequestPayload Element request) {
        return single("CreateChangeResponse", add(text(request, "title"), text(request, "system")));
    }

    @PayloadRoot(namespace = NAMESPACE, localPart = "GetChangeRequest")
    @ResponsePayload
    public Element get(@RequestPayload Element request) {
        long id = id(request);
        return single("GetChangeResponse", found(id, changes.get(id)));
    }

    @PayloadRoot(namespace = NAMESPACE, localPart = "ListChangesRequest")
    @ResponsePayload
    public Element list(@RequestPayload Element request) {
        String system = text(request, "system");
        List<Change> matching = changes.values().stream()
                .filter(change -> system.isEmpty() || change.system().equals(system))
                .sorted(Comparator.comparingLong(Change::id))
                .limit(50)
                .toList();
        Element response = response("ListChangesResponse");
        matching.forEach(change -> append(response, change));
        return response;
    }

    @PayloadRoot(namespace = NAMESPACE, localPart = "ApproveChangeRequest")
    @ResponsePayload
    public Element approve(@RequestPayload Element request) {
        long id = id(request);
        return single("ApproveChangeResponse", found(id, changes.computeIfPresent(id,
                (key, old) -> new Change(id, old.title(), old.system(), "APPROVED"))));
    }

    @PayloadRoot(namespace = NAMESPACE, localPart = "DeleteChangeRequest")
    @ResponsePayload
    public Element delete(@RequestPayload Element request) {
        Element response = response("DeleteChangeResponse");
        child(response, "deleted", String.valueOf(changes.remove(id(request)) != null));
        return response;
    }

    private Change add(String title, String system) {
        long id = ids.incrementAndGet();
        Change change = new Change(id, title, system, "OPEN");
        changes.put(id, change);
        return change;
    }

    private static Change found(long id, Change change) {
        if (change == null) {
            throw new UnknownChange(id);
        }
        return change;
    }

    private static long id(Element request) {
        return Long.parseLong(text(request, "id").strip());
    }

    private static String text(Element request, String name) {
        var nodes = request.getElementsByTagNameNS(NAMESPACE, name);
        return nodes.getLength() == 0 ? "" : nodes.item(0).getTextContent();
    }

    private static Element response(String name) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            Document document = factory.newDocumentBuilder().newDocument();
            Element element = document.createElementNS(NAMESPACE, name);
            document.appendChild(element);
            return element;
        } catch (ParserConfigurationException error) {
            throw new IllegalStateException(error);
        }
    }

    private static Element single(String name, Change change) {
        Element response = response(name);
        append(response, change);
        return response;
    }

    private static void append(Element parent, Change change) {
        Element element = child(parent, "change", null);
        child(element, "id", String.valueOf(change.id()));
        child(element, "title", change.title());
        child(element, "system", change.system());
        child(element, "status", change.status());
    }

    private static Element child(Element parent, String name, String value) {
        Element element = parent.getOwnerDocument().createElementNS(NAMESPACE, name);
        if (value != null) {
            element.setTextContent(value);
        }
        parent.appendChild(element);
        return element;
    }
}
