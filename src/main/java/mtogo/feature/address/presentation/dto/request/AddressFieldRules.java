package mtogo.feature.address.presentation.dto.request;

/**
 * The rules and API descriptions shared by every request field that takes an
 * entered address.
 */
public final class AddressFieldRules
{
    /**
     * A house number from 1 to 999 after the street name, optionally followed by a
     * letter, and optionally floor and door after a comma, as in "Nørregade 10B, 2.
     * th". The street name holds no comma, so a number after a comma is never read
     * as the house number.
     */
    public static final String STREET_PATTERN = "\\s*[^\\s,][^,]*\\s[1-9]\\d{0,2}\\p{L}?\\s*(,.*)?";
    public static final String STREET_MESSAGE = "must contain a house number from 1 to 999 after the street name";
    public static final String STREET_DESCRIPTION = "Street name and house number from 1 to 999, optionally with a letter. Floor and door may follow after a comma. They are kept as entered and not checked.";
    public static final String CITY_DESCRIPTION = "Replaced by the address register's name for the postal code when the register checks it";

    private AddressFieldRules()
    {
    }
}
