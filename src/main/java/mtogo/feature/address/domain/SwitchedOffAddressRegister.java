package mtogo.feature.address.domain;

// Used when the backend has no API key: every address is accepted with only
// the house-number rule, without a warning or a count per address.
public class SwitchedOffAddressRegister implements IAddressRegister
{
    @Override
    public RegisterAnswer checkDeliveryAddress(String street, String postalCode, String city)
    {
        return new RegisterAnswer.NotChecked();
    }

    @Override
    public RegisterAnswer checkPostalCode(String postalCode)
    {
        return new RegisterAnswer.NotChecked();
    }
}
