package mtogo.feature.address.domain;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.net.ConnectException;
import java.net.ServerSocket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import mtogo.feature.address.domain.RegisterAnswer.Matched;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

class DanskAdresseApiRegisterTest
{
    private static final String BASE_URL = "https://register.example.test";
    private static final String API_KEY = "test-key";

    private final RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final DanskAdresseApiRegister register = new DanskAdresseApiRegister(builder, API_KEY);

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/address/dansk-adresse-api-register/check-delivery-address.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Check delivery address - a category A or B result is a match, category C or no result is unknown, and an answer without what the check needs can't answer")
    void checkDeliveryAddressReadsCategory(String category, String result, String expected, String reason)
    {
        server.expect(requestTo(startsWith(BASE_URL + "/dawa/datavask/adgangsadresser")))
                .andRespond(json(cleanedAddresses(category, result)));

        RegisterAnswer answer = register.checkDeliveryAddress("Nørregade 10", "1165", "København K");

        assertThat(answer.getClass().getSimpleName(), is(expected));
        if (answer instanceof Matched matched)
        {
            String postalCode = result.equals("OTHER_POSTAL_CODE") ? "2100" : "1165";
            assertThat(matched, is(new Matched(postalCode, "Register City")));
        }
        server.verify();
    }

    @ParameterizedTest(name = "[{index}] {3}")
    @CsvFileSource(resources = "/testcases/address/dansk-adresse-api-register/check-postal-code.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Check postal code - a known postal code is a match, 404 is unknown, and an answer without a name can't answer")
    void checkPostalCodeReadsStatus(int status, String name, String expected, String reason)
    {
        String body = name == null ? "{\"nr\": \"1165\"}" : "{\"nr\": \"1165\", \"navn\": \"%s\"}".formatted(name);
        server.expect(requestTo(BASE_URL + "/dawa/postnumre/1165")).andExpect(method(HttpMethod.GET))
                .andRespond(status == 200 ? json(body) : withStatus(HttpStatus.valueOf(status)));

        RegisterAnswer answer = register.checkPostalCode("1165");

        assertThat(answer.getClass().getSimpleName(), is(expected));
        if (answer instanceof Matched matched)
        {
            assertThat(matched, is(new Matched("1165", name)));
        }
        server.verify();
    }

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvFileSource(resources = "/testcases/address/dansk-adresse-api-register/register-unavailable.csv", numLinesToSkip = 1)
    @DisplayName("Register unavailable - a refused key, a used-up quota, a server error, no connection or a timeout can't answer")
    void unavailableRegisterCantAnswer(String failure, String expected, String reason)
    {
        server.expect(requestTo(startsWith(BASE_URL + "/dawa/datavask/adgangsadresser"))).andRespond(fail(failure));
        server.expect(requestTo(BASE_URL + "/dawa/postnumre/1165")).andRespond(fail(failure));

        RegisterAnswer deliveryAddress = register.checkDeliveryAddress("Nørregade 10", "1165", "København K");
        RegisterAnswer postalCode = register.checkPostalCode("1165");

        assertThat(deliveryAddress.getClass().getSimpleName(), is(expected));
        assertThat(postalCode.getClass().getSimpleName(), is(expected));
        assertThat(deliveryAddress.toString(), not(containsString(API_KEY)));
        server.verify();
    }

    @Test
    @DisplayName("Check delivery address - sends the key as a bearer token and the address without floor and door")
    void checkDeliveryAddressSendsKeyAndAddress()
    {
        server.expect(requestTo(startsWith(BASE_URL + "/dawa/datavask/adgangsadresser")))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + API_KEY))
                .andExpect(request -> assertThat(addressQuery(request.getURI()), is("Nørregade 10B, 1165 København K")))
                .andRespond(json("{\"kategori\": \"C\", \"resultater\": []}"));

        register.checkDeliveryAddress("Nørregade 10B, 2. th", "1165", "København K");

        server.verify();
    }

    @Test
    @DisplayName("Check postal code - sends the key as a bearer token")
    void checkPostalCodeSendsKey()
    {
        server.expect(requestTo(BASE_URL + "/dawa/postnumre/2900"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + API_KEY))
                .andRespond(json("{\"nr\": \"2900\", \"navn\": \"Hellerup\"}"));

        register.checkPostalCode("2900");

        server.verify();
    }

    @Test
    @DisplayName("Timeout - a register that accepts the connection but never answers can't answer once the timeout ends")
    void silentRegisterCantAnswerAfterTimeout() throws IOException
    {
        // The operating system accepts the connection, but nothing ever answers.
        try (ServerSocket silent = new ServerSocket(0))
        {
            AddressRegisterProperties properties = new AddressRegisterProperties(API_KEY,
                    "http://localhost:" + silent.getLocalPort(), Duration.ofMillis(200));
            DanskAdresseApiRegister silentRegister = new DanskAdresseApiRegister(
                    AddressRegisterConfig.restClient(properties), API_KEY);

            long start = System.nanoTime();
            RegisterAnswer answer = silentRegister.checkPostalCode("1165");
            Duration waited = Duration.ofNanos(System.nanoTime() - start);

            assertThat(answer, instanceOf(RegisterAnswer.Unavailable.class));
            assertThat(waited, lessThan(Duration.ofSeconds(2)));
        }
    }

    private static ResponseCreator json(String body)
    {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }

    private static ResponseCreator fail(String failure)
    {
        return switch (failure)
        {
            case "connectionError" -> withException(new ConnectException("Connection refused"));
            case "timeout" -> withException(new SocketTimeoutException("Read timed out"));
            default -> withStatus(HttpStatus.valueOf(Integer.parseInt(failure)));
        };
    }

    // DAWA's JSON, with its Danish field names, for a category and one of the
    // result shapes the CSV file names.
    private static String cleanedAddresses(String category, String result)
    {
        String results = switch (result)
        {
            case "NONE" -> "[]";
            case "WITHOUT_ADDRESS" -> "[{\"adresse\": null}]";
            case "WITHOUT_POSTAL_CODE" -> "[{\"adresse\": {\"postnrnavn\": \"Register City\"}}]";
            case "WITHOUT_CITY" -> "[{\"adresse\": {\"postnr\": \"1165\"}}]";
            default -> """
                    [{"adresse": {"vejnavn": "Nørregade", "husnr": "10", "postnr": "%s", "postnrnavn": "Register City"},
                      "aktueladresse": null}]
                    """.formatted(result.equals("OTHER_POSTAL_CODE") ? "2100" : "1165");
        };
        String categoryField = category == null ? "" : "\"kategori\": \"%s\", ".formatted(category);
        return "{%s\"resultater\": %s}".formatted(categoryField, results);
    }

    // The address the adapter sends in DAWA's "betegnelse" query parameter.
    private static String addressQuery(URI uri)
    {
        String encoded = UriComponentsBuilder.fromUri(uri).build(true).getQueryParams().getFirst("betegnelse");
        return URLDecoder.decode(encoded, StandardCharsets.UTF_8);
    }
}
