package mtogo.feature.address.domain;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Checks addresses against DanskAdresseAPI, which serves DAWA's endpoints and
 * JSON with an API key (ADR-012). DAWA's names are Danish, so the records below
 * map its fields to English names.
 */
public class DanskAdresseApiRegister implements IAddressRegister
{
    private final RestClient client;

    public DanskAdresseApiRegister(RestClient.Builder client, String apiKey)
    {
        this.client = client.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey).build();
    }

    @Override
    public RegisterAnswer checkDeliveryAddress(String street, String postalCode, String city)
    {
        // Floor and door follow the comma, and are not checked.
        String address = "%s, %s %s".formatted(street.split(",", 2)[0].strip(), postalCode, city);
        try
        {
            CleanedAddresses cleaned = client.get().uri(uri -> uri.path("/dawa/datavask/adgangsadresser")
                    .queryParam("betegnelse", "{address}").build(address)).retrieve().body(CleanedAddresses.class);
            return cleaned == null ? new RegisterAnswer.Unavailable("answered without a body") : cleaned.toAnswer();
        } catch (RestClientException e)
        {
            return unavailable(e);
        }
    }

    @Override
    public RegisterAnswer checkPostalCode(String postalCode)
    {
        try
        {
            PostalCodeArea area = client.get().uri("/dawa/postnumre/{number}", postalCode).retrieve()
                    .body(PostalCodeArea.class);
            return area == null || area.name() == null
                    ? new RegisterAnswer.Unavailable("answered without the postal code's name")
                    : new RegisterAnswer.Matched(postalCode, area.name());
        } catch (RestClientException e)
        {
            return isNotFound(e) ? new RegisterAnswer.Unknown() : unavailable(e);
        }
    }

    private static boolean isNotFound(RestClientException e)
    {
        return e instanceof HttpStatusCodeException status && status.getStatusCode().value() == 404;
    }

    // The exception's message holds the URL with the address, so only the status
    // or the kind of failure is kept.
    private static RegisterAnswer unavailable(RestClientException e)
    {
        String reason = e instanceof HttpStatusCodeException status
                ? "answered " + status.getStatusCode().value()
                : e.getMostSpecificCause().getClass().getSimpleName();
        return new RegisterAnswer.Unavailable(reason);
    }

    // DAWA's datavask response. Category A is an exact match, B a match with
    // small differences and C an uncertain one. The results are sorted best first.
    @JsonIgnoreProperties(ignoreUnknown = true)
    record CleanedAddresses(@JsonProperty("kategori") String category, @JsonProperty("resultater") List<Result> results)
    {
        // Only an answer that there is no such address refuses it. An answer the
        // check can't read is treated like a register that can't answer.
        RegisterAnswer toAnswer()
        {
            if (category == null)
            {
                return new RegisterAnswer.Unavailable("answered without a category");
            }
            boolean isCertain = category.equals("A") || category.equals("B");
            if (!isCertain || results == null || results.isEmpty())
            {
                return new RegisterAnswer.Unknown();
            }
            Address best = results.getFirst().address();
            if (best == null || best.postalCode() == null || best.city() == null)
            {
                return new RegisterAnswer.Unavailable("answered a match without its postal code and name");
            }
            return new RegisterAnswer.Matched(best.postalCode(), best.city());
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        record Result(@JsonProperty("adresse") Address address)
        {
        }

        // The city is the register's name for the postal code.
        @JsonIgnoreProperties(ignoreUnknown = true)
        record Address(@JsonProperty("postnr") String postalCode, @JsonProperty("postnrnavn") String city)
        {
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PostalCodeArea(@JsonProperty("navn") String name)
    {
    }
}
