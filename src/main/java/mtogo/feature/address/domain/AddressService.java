package mtogo.feature.address.domain;

import java.util.List;
import java.util.function.Supplier;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import mtogo.exceptions.BadRequestException;
import mtogo.exceptions.BrokenRuleDTO;
import mtogo.feature.address.presentation.dto.request.AddressFieldPaths;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Checks the addresses a customer enters against the address register
 * (ADR-012). An accepted address gets the register's name for its postal code
 * as its city. When the register can't answer, the address is accepted
 * unchecked, logged and counted, so ordering never depends on the register.
 */
@Slf4j
@Service
public class AddressService
{
    public static final String UNCHECKED_ADDRESSES = "mtogo.addresses.unchecked";

    private final IAddressRegister register;
    private final Counter uncheckedAddresses;

    public AddressService(IAddressRegister register, MeterRegistry registry)
    {
        this.register = register;
        uncheckedAddresses = Counter.builder(UNCHECKED_ADDRESSES)
                .description(
                        "Addresses accepted without the address register check, because the register couldn't answer")
                .register(registry);
    }

    /**
     * Checks an entered delivery address. Refuses an address the register doesn't
     * know or knows with another postal code, naming the field at its path in
     * {@code paths}.
     */
    public CheckedAddress checkDeliveryAddress(AddressFieldPaths paths, String street, String postalCode, String city)
    {
        String enteredStreet = street.strip();
        String enteredCity = city.strip();
        RegisterAnswer answer = register.checkDeliveryAddress(enteredStreet, postalCode, enteredCity);
        if (answer instanceof RegisterAnswer.Matched matched && !matched.postalCode().equals(postalCode))
        {
            throw refusal("The postal code does not match the delivery address", paths.postalCode(),
                    "must be %s, the address register's postal code for the address".formatted(matched.postalCode()));
        }
        String storedCity = cityToStore(answer, enteredCity,
                () -> refusal("The address register does not know the delivery address", paths.street(),
                        "must be a real Danish address with a house number"));
        return new CheckedAddress(enteredStreet, postalCode, storedCity);
    }

    /**
     * Checks that the postal code a customer registers with exists. Postal code,
     * city and country must already be known to be supplied together, which
     * {@link AddressValidator} checks. Returns {@code null} when no postal area is
     * supplied.
     */
    public CheckedAddress checkPostalArea(AddressFieldPaths paths, String postalCode, String city)
    {
        if (!StringUtils.hasText(postalCode))
        {
            return null;
        }
        String enteredPostalCode = postalCode.strip();
        String storedCity = cityToStore(register.checkPostalCode(enteredPostalCode), city.strip(),
                () -> refusal("The address register does not know the postal code", paths.postalCode(),
                        "must be a Danish postal code"));
        return new CheckedAddress(null, enteredPostalCode, storedCity);
    }

    // The register's name for the postal code, or the entered city when the
    // register didn't check the address.
    private String cityToStore(RegisterAnswer answer, String enteredCity, Supplier<BadRequestException> unknown)
    {
        return switch (answer)
        {
            case RegisterAnswer.Matched matched -> matched.city();
            case RegisterAnswer.Unknown _ -> throw unknown.get();
            case RegisterAnswer.Unavailable unavailable -> {
                acceptUnchecked(unavailable);
                yield enteredCity;
            }
            case RegisterAnswer.NotChecked _ -> enteredCity;
        };
    }

    // The address itself is personal data, so the warning holds only the reason.
    private void acceptUnchecked(RegisterAnswer.Unavailable unavailable)
    {
        log.warn("Address accepted unchecked: the address register could not answer ({})", unavailable.reason());
        uncheckedAddresses.increment();
    }

    private static BadRequestException refusal(String detail, String field, String message)
    {
        return new BadRequestException(detail, List.of(new BrokenRuleDTO(field, message)));
    }
}
