package mtogo.exceptions;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import mtogo.testsupport.AuthenticatedEndpointTest;
import mtogo.testsupport.SharedDatabase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

@AuthenticatedEndpointTest
@SharedDatabase
@Import({ValidationTestEndpoints.class, ValidationTestEndpoints.Controller.class})
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest
{
    private static final String PROBLEM = "#/components/schemas/ValidationProblemDTO";

    @LocalServerPort
    int port;

    @Test
    @DisplayName("Api exception - is logged once as a warning and still answered with ProblemDetail")
    void apiExceptionIsLoggedOnceAsWarning(CapturedOutput output)
    {
        given().port(port).get("/v1/restaurants/{id}/menus", -1).then().statusCode(404)
                .contentType("application/problem+json").body("detail", equalTo("Restaurant not found with id: -1"))
                .body("instance", equalTo("/v1/restaurants/-1/menus"));

        List<String> logLines = output.getOut().lines()
                .filter(line -> line.contains("Restaurant not found with id: -1")).toList();
        assertThat(logLines, hasSize(1));
        assertThat(logLines.getFirst(), containsString("WARN"));
    }

    // fields and messages list the entries in order, separated by |. A - in
    // fields is an entry without a field, and NULL for both means no errors.
    @ParameterizedTest(name = "[{index}] {8}")
    @CsvFileSource(resources = "/testcases/exceptions/global-exception-handler/validation-errors.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Validation error - names each broken rule's field as the client sends it, with the rule's message")
    void validationErrors(String method, String request, String limitHeader, String body, int expected, String detail,
            String fields, String messages, String reason)
    {
        ValidatableResponse response = send(method, request, limitHeader, body).statusCode(expected)
                .contentType("application/problem+json").body("status", is(expected)).body("title", is("Bad Request"))
                .body("detail", is(detail));

        if (messages == null)
        {
            response.body("$", not(hasKey("errors")));
        } else
        {
            List<String> expectedFields = Arrays.stream(fields.split("\\|", -1))
                    .map(field -> field.equals("-") ? null : field).toList();
            response.body("errors.field", is(expectedFields)).body("errors.message",
                    is(List.of(messages.split("\\|"))));
        }
    }

    // The JVM's locale is not a parameter here: it is set when the JVM starts, so
    // issue #114 shows it by running this class with a Danish and an English JVM.
    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/exceptions/global-exception-handler/validation-message-language.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Validation error - answers the message in English whatever language the client asks for")
    void validationMessageIgnoresClientLanguage(String acceptLanguage, int expected, String message, String reason)
    {
        RequestSpecification spec = given().port(port).contentType(ContentType.JSON)
                .body("{\"owner\":\"Ann\",\"lines\":[{\"quantity\":1,\"unit_price\":\"1.00\"}]}");
        if (acceptLanguage != null)
        {
            spec.header("Accept-Language", acceptLanguage);
        }
        spec.put(ValidationTestEndpoints.PATH + "/basket").then().statusCode(expected).body("errors.message",
                is(List.of(message)));
    }

    @Test
    @DisplayName("API contract - the 400 of an endpoint that validates its body or parameters describes errors")
    void validationProblemContract()
    {
        String operations = "paths.'" + ValidationTestEndpoints.PATH;
        given().port(port).get("/v3/api-docs").then().statusCode(200)
                .body(operations + "/basket'.put.responses.'400'.description", is("The basket breaks the rules"))
                .body(operations + "/basket'.put.responses.'400'.content.'application/problem+json'.schema.$ref",
                        is(PROBLEM))
                .body(operations + "/items/{id}'.get.responses.'400'.content.'application/problem+json'.schema.$ref",
                        is(PROBLEM))
                .body(operations + "/search'.get.responses.'400'.content.'application/problem+json'.schema.$ref",
                        is(PROBLEM))
                .body(operations + "/ids'.get.responses.'400'.content.'application/problem+json'.schema.$ref",
                        is(PROBLEM))
                .body(operations + "/filter'.get.responses.'400'.content.'application/problem+json'.schema.$ref",
                        is(PROBLEM))
                .body(operations + "/range'.get.responses.'400'.content.'application/problem+json'.schema.$ref",
                        is(PROBLEM))
                .body(operations + "/unvalidated'.get.responses", not(hasKey("400")))
                .body("components.schemas.ValidationProblemDTO.properties.errors.items.$ref",
                        is("#/components/schemas/BrokenRuleDTO"));
    }

    @Test
    @DisplayName("API contract - the documented 400 has the properties of the response")
    void validationProblemSchemaMatchesResponse()
    {
        JsonPath docs = given().port(port).get("/v3/api-docs").then().statusCode(200).extract().jsonPath();
        Map<String, Object> problem = send("PUT", ValidationTestEndpoints.PATH + "/basket", null, "{}").statusCode(400)
                .extract().jsonPath().getMap("$");

        assertThat(docs.getMap("components.schemas.ValidationProblemDTO.properties").keySet(), is(problem.keySet()));
        assertThat(docs.getMap("components.schemas.BrokenRuleDTO.properties").keySet(),
                is(((Map<?, ?>) ((List<?>) problem.get("errors")).getFirst()).keySet()));
    }

    private ValidatableResponse send(String method, String request, String limitHeader, String body)
    {
        RequestSpecification spec = given().port(port).urlEncodingEnabled(false);
        if (limitHeader != null)
        {
            spec.header("X-Limit", limitHeader);
        }
        if (body != null)
        {
            spec.contentType(ContentType.JSON).body(body);
        }
        return spec.request(method, request).then();
    }
}
