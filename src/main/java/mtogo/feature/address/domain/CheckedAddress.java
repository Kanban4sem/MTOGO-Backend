package mtogo.feature.address.domain;

/**
 * An address the address service accepted, with the city to store. A postal
 * area from registration has no street.
 */
public record CheckedAddress(String street, String postalCode, String city)
{
}
