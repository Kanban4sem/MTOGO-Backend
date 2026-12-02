package mtogo.feature.address.domain;

// Hides the address register (ADR-012), so the rest of the backend and the
// tests never depend on the API behind it.
public interface IAddressRegister
{
    /**
     * Checks a delivery address by its street, house number, postal code and city.
     * Floor and door after a comma in the street are not checked. A match carries
     * the register's postal code, which can differ from the one given. Never
     * throws: a register that can't answer gives
     * {@link RegisterAnswer.Unavailable}.
     */
    RegisterAnswer checkDeliveryAddress(String street, String postalCode, String city);

    /**
     * Checks that the postal code exists. A match carries the register's name for
     * it. Never throws, like {@link #checkDeliveryAddress}.
     */
    RegisterAnswer checkPostalCode(String postalCode);
}
