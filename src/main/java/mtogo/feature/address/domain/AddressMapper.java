package mtogo.feature.address.domain;

import mtogo.feature.address.presentation.dto.response.AddressDTO;
import mtogo.feature.address.presentation.dto.response.SavedDeliveryAddressDTO;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class AddressMapper
{
    public Address toPostalArea(CheckedAddress postalArea)
    {
        return postalArea == null ? null : toPostalArea(postalArea.postalCode(), postalArea.city());
    }

    /**
     * A postal area that isn't checked against the address register, such as a
     * seeded user's. Returns {@code null} without a postal code.
     */
    public Address toPostalArea(String code, String city)
    {
        if (!StringUtils.hasText(code))
        {
            return null;
        }
        Address address = new Address();
        address.changeDeliveryAddress(null, code.strip(), city.strip());
        return address;
    }

    public AddressDTO toDTO(Address address)
    {
        if (address == null)
        {
            return null;
        }
        PostalCode postalCode = address.getPostalCode();
        return new AddressDTO(postalCode.getCode(), postalCode.getCity(), postalCode.getCountry(), address.isDefault(),
                address.getStreet());
    }

    public Address toDeliveryAddress(String street, String code, String city)
    {
        Address address = new Address();
        updateDeliveryAddress(address, street, code, city);
        return address;
    }

    public Address toDeliveryAddress(CheckedAddress checked)
    {
        return toDeliveryAddress(checked.street(), checked.postalCode(), checked.city());
    }

    public void updateDeliveryAddress(Address address, CheckedAddress checked)
    {
        updateDeliveryAddress(address, checked.street(), checked.postalCode(), checked.city());
    }

    private static void updateDeliveryAddress(Address address, String street, String code, String city)
    {
        address.changeDeliveryAddress(street.strip(), code, city.strip());
    }

    public SavedDeliveryAddressDTO toSavedDeliveryAddressDTO(Address address)
    {
        PostalCode postalCode = address.getPostalCode();
        return new SavedDeliveryAddressDTO(address.getId(), address.getStreet(), postalCode.getCode(),
                postalCode.getCity(), postalCode.getCountry(), address.isDefault());
    }
}
