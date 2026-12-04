package mtogo.feature.support.presentation;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;

import java.util.HashMap;
import java.util.Map;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import mtogo.feature.order.OrderTestData;
import mtogo.security.JwtService;
import mtogo.testsupport.AuthenticatedEndpointTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AuthenticatedEndpointTest
class SupportControllerTest extends OrderTestData
{
    private static final String CONVERSATIONS = "/v1/support-conversations";
    private static final String CONTACT = "/v1/admin/restaurants/{restaurantId}/managers/{managerId}/support-conversations";
    private static final String CLOSURE = "/v1/admin/support-conversations/{id}/closure";
    private static final Map<String, String> OPEN_REQUEST = Map.of("subject", "  Restaurant profile  ", "message",
            "  Can we discuss the profile?  ");

    @LocalServerPort
    int port;
    @Autowired
    JwtService tokens;

    @BeforeEach
    @Override
    protected void cleanDatabase()
    {
        jdbc.update("DELETE FROM support_messages");
        jdbc.update("DELETE FROM support_conversations");
        super.cleanDatabase();
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/support/support-controller/conversation-access.csv", numLinesToSkip = 1)
    @DisplayName("Support conversation access is limited to the account and admins")
    void conversationAccess(String role, int readStatus, int sendStatus, String reason)
    {
        long ownerId = customer();
        long id = openFor(ownerId);
        String path = CONVERSATIONS + "/" + id;
        RequestSpecification caller = switch (role)
        {
            case "ANONYMOUS" -> given().port(port);
            case "OWNER" -> request(ownerId);
            default -> request(user("caller@example.test", role));
        };
        caller.get(path).then().statusCode(readStatus);
        caller.get(path + "/messages").then().statusCode(readStatus);
        caller.contentType("application/json").body(Map.of("message", "Reply")).post(path + "/messages").then()
                .statusCode(sendStatus);
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvFileSource(resources = "/testcases/support/support-controller/open-conversation-fields.csv", numLinesToSkip = 1)
    @DisplayName("Opening a conversation requires a subject and an initial message")
    void openConversationFields(String subject, int subjectLength, String message, int messageLength, String reason,
            int expected)
    {
        var body = new HashMap<String, String>();
        addField(body, "subject", subject, subjectLength);
        addField(body, "message", message, messageLength);
        request(customer()).contentType("application/json").body(body).post(CONVERSATIONS).then().statusCode(expected);
    }

    @Test
    @DisplayName("An admin contacts a restaurant manager, exchanges messages and closes the conversation")
    void adminContactsManagerAndClosesConversation()
    {
        long restaurantId = restaurant("MTOGO Kitchen", true);
        long otherRestaurantId = restaurant("Other Kitchen", true);
        long managerId = restaurantManager("manager@example.test", restaurantId);
        long colleagueId = restaurantManager("colleague@example.test", restaurantId);
        long adminId = user("admin@example.test", "ADMIN");
        long otherAdminId = user("another-admin@example.test", "ADMIN");
        contact(colleagueId, restaurantId, managerId).statusCode(403);
        contact(adminId, otherRestaurantId, managerId).statusCode(404);
        contact(adminId, restaurantId, customer()).statusCode(404);
        jdbc.update("UPDATE users SET is_active = false WHERE id = ?", colleagueId);
        contact(adminId, restaurantId, colleagueId).statusCode(404);
        jdbc.update("UPDATE users SET is_active = true WHERE id = ?", colleagueId);

        var created = contact(adminId, restaurantId, managerId).statusCode(201).body("status", is("OPEN"))
                .body("userId", is((int) managerId)).body("restaurantId", is((int) restaurantId))
                .body("subject", is("Restaurant profile")).extract();
        int id = created.path("id");
        String path = CONVERSATIONS + "/" + id;
        assertThat(created.header("Location"), is(path));
        String messages = path + "/messages";

        request(managerId).get(CONVERSATIONS).then().statusCode(200).body("items.id", contains(id));
        request(colleagueId).get(CONVERSATIONS).then().statusCode(200).body("items", empty());
        request(colleagueId).get(path).then().statusCode(404);
        request(otherAdminId).get(CONVERSATIONS).then().statusCode(200).body("items.id", contains(id));
        request(managerId).contentType("application/json").body(Map.of("message", "  Yes, of course.  ")).post(messages)
                .then().statusCode(201).body("sender", is("USER")).body("message", is("Yes, of course."));
        request(otherAdminId).get(messages + "?size=1").then().statusCode(200).body("totalItems", is(2))
                .body("items[0].sender", is("ADMIN")).body("items[0].message", is("Can we discuss the profile?"));
        request(otherAdminId).get(messages + "?size=1&page=2").then().statusCode(200).body("items[0].authorId",
                is((int) managerId));
        request(managerId).put(CLOSURE, id).then().statusCode(403);
        String closedAt = request(adminId).put(CLOSURE, id).then().statusCode(200).body("status", is("CLOSED"))
                .body("closedByAdminId", is((int) adminId)).body("closedAt", notNullValue()).extract().path("closedAt");
        request(otherAdminId).put(CLOSURE, id).then().statusCode(200).body("closedAt", is(closedAt))
                .body("closedByAdminId", is((int) adminId));
        for (long sender : new long[]{managerId, adminId})
        {
            request(sender).contentType("application/json").body(Map.of("message", "Reply")).post(messages).then()
                    .statusCode(409);
        }
        request(managerId).get(path).then().statusCode(200).body("status", is("CLOSED"));
        request(managerId).get(messages).then().statusCode(200).body("totalItems", is(2));
    }

    private long openFor(long userId)
    {
        return request(userId).contentType("application/json").body(OPEN_REQUEST).post(CONVERSATIONS).then()
                .statusCode(201).extract().jsonPath().getLong("id");
    }

    private ValidatableResponse contact(long adminId, long restaurantId, long managerId)
    {
        return request(adminId).contentType("application/json").body(OPEN_REQUEST)
                .post(CONTACT, restaurantId, managerId).then();
    }

    private static void addField(Map<String, String> body, String field, String input, int length)
    {
        if (!input.equals("missing"))
        {
            body.put(field, (input.equals("blank") ? " " : "x").repeat(length));
        }
    }

    private RequestSpecification request(long userId)
    {
        return given().port(port).auth().oauth2(tokens.issue(userId, 0, primaryRole(userId)).value());
    }
}
