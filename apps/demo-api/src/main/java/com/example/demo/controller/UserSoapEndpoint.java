package com.example.demo.controller;

import com.example.demo.model.UserModels.Role;
import com.example.demo.model.UserModels.User;
import com.example.demo.model.UserModels.UserRequest;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.Source;
import javax.xml.transform.dom.DOMSource;
import org.springframework.ws.server.endpoint.annotation.Endpoint;
import org.springframework.ws.server.endpoint.annotation.PayloadRoot;
import org.springframework.ws.server.endpoint.annotation.RequestPayload;
import org.springframework.ws.server.endpoint.annotation.ResponsePayload;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** SOAP over the same in-memory users as the REST controller. A failure is answered with a SOAP fault. */
@Endpoint
public class UserSoapEndpoint {

    private static final String NS = "http://example.com/demo/users";

    private final UserController users;

    public UserSoapEndpoint(UserController users) {
        this.users = users;
    }

    @PayloadRoot(namespace = NS, localPart = "ListUsersRequest")
    @ResponsePayload
    public Source list(@RequestPayload Element request) throws ParserConfigurationException {
        String role = text(request, "role");
        return response("ListUsersResponse", users.list(role == null ? null : Role.valueOf(role), 0, 100));
    }

    @PayloadRoot(namespace = NS, localPart = "GetUserRequest")
    @ResponsePayload
    public Source get(@RequestPayload Element request) throws ParserConfigurationException {
        return response("GetUserResponse", List.of(users.get(Long.parseLong(text(request, "id")))));
    }

    @PayloadRoot(namespace = NS, localPart = "CreateUserRequest")
    @ResponsePayload
    public Source create(@RequestPayload Element request) throws ParserConfigurationException {
        String role = text(request, "role");
        UserRequest user = new UserRequest(text(request, "name"), text(request, "email"),
                role == null ? null : Role.valueOf(role), null);
        return response("CreateUserResponse", List.of(users.create(user)));
    }

    private static String text(Element parent, String name) {
        var found = parent.getElementsByTagNameNS(NS, name);
        return found.getLength() == 0 ? null : found.item(0).getTextContent().trim();
    }

    private static Source response(String name, List<User> found) throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        Document document = factory.newDocumentBuilder().newDocument();
        Element root = append(document, document, name, null);
        for (User user : found) {
            Element element = append(document, root, "user", null);
            append(document, element, "id", String.valueOf(user.id()));
            append(document, element, "name", user.name());
            append(document, element, "email", user.email());
            append(document, element, "role", user.role().name());
            append(document, element, "active", String.valueOf(user.active()));
        }
        return new DOMSource(document);
    }

    private static Element append(Document document, org.w3c.dom.Node parent, String name, String text) {
        Element element = document.createElementNS(NS, name);
        if (text != null) {
            element.setTextContent(text);
        }
        parent.appendChild(element);
        return element;
    }
}
