package mtogo.feature.address.domain;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import mtogo.exceptions.ApiException;
import mtogo.feature.address.presentation.dto.request.AddressFieldPaths;
import mtogo.testsupport.BrokenRuleUtil;
import mtogo.testsupport.FakeAddressRegister;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

class AddressServiceTest
{
    private final FakeAddressRegister register = new FakeAddressRegister();
    private final MeterRegistry registry = new SimpleMeterRegistry();
    private final AddressService addresses = new AddressService(register, registry);

    @ParameterizedTest(name = "[{index}] {5}")
    @CsvFileSource(resources = "/testcases/address/address-service/check-delivery-address.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Check delivery address - accepts an address by the address register's answer and gives it the register's city")
    void checkDeliveryAddressFollowsRegister(FakeAddressRegister.Answer answer, String expected, String expectedField,
            String expectedCity, double expectedUnchecked, String reason)
    {
        register.answer(answer);
        AddressFieldPaths paths = AddressFieldPaths.in("deliveryAddress");

        if (expected.equals("ACCEPT"))
        {
            CheckedAddress checked = addresses.checkDeliveryAddress(paths, " Nørregade 10, 2. th ", "1165", " Kbh K ");
            assertThat(checked, is(new CheckedAddress("Nørregade 10, 2. th", "1165", expectedCity)));
        } else
        {
            ApiException exception = assertThrows(ApiException.class,
                    () -> addresses.checkDeliveryAddress(paths, "Nørregade 10", "1165", "Kbh K"));
            assertThat(exception.getClass().getSimpleName(), is(expected));
            assertThat(BrokenRuleUtil.fields(exception), contains(expectedField));
        }
        assertThat(uncheckedAddresses(), is(expectedUnchecked));
    }

    @ParameterizedTest(name = "[{index}] {6}")
    @CsvFileSource(resources = "/testcases/address/address-service/check-postal-area.csv", numLinesToSkip = 1, nullValues = "NULL")
    @DisplayName("Check postal area - checks the postal code against the address register and gives it the register's city")
    void checkPostalAreaFollowsRegister(FakeAddressRegister.Answer answer, boolean hasPostalArea, String expected,
            String expectedField, String expectedCity, double expectedUnchecked, String reason)
    {
        register.answer(answer);
        String postalCode = hasPostalArea ? " 2900 " : null;
        String city = hasPostalArea ? " Hellerup C " : null;

        if (expected.equals("ACCEPT"))
        {
            CheckedAddress checked = addresses.checkPostalArea(AddressFieldPaths.TOP_LEVEL, postalCode, city);
            assertThat(checked, is(hasPostalArea ? new CheckedAddress(null, "2900", expectedCity) : null));
        } else
        {
            ApiException exception = assertThrows(ApiException.class,
                    () -> addresses.checkPostalArea(AddressFieldPaths.TOP_LEVEL, postalCode, city));
            assertThat(exception.getClass().getSimpleName(), is(expected));
            assertThat(BrokenRuleUtil.fields(exception), contains(expectedField));
        }
        assertThat(uncheckedAddresses(), is(expectedUnchecked));
    }

    private double uncheckedAddresses()
    {
        return registry.get(AddressService.UNCHECKED_ADDRESSES).counter().count();
    }
}
