package mtogo.feature.address.presentation.dto.request;

/**
 * Where an entered address's fields are in a request body. Each request DTO
 * that takes an address declares its paths, so the domain refuses an address at
 * the field the customer fixes without knowing the request's shape.
 */
public record AddressFieldPaths(String street, String postalCode)
{
    /**
     * The address's fields are at the top level of the request body.
     */
    public static final AddressFieldPaths TOP_LEVEL = new AddressFieldPaths("street", "postalCode");

    /**
     * The address's fields are inside an object of the request body, such as
     * {@code deliveryAddress}.
     */
    public static AddressFieldPaths in(String objectName)
    {
        return new AddressFieldPaths(objectName + "." + TOP_LEVEL.street(), objectName + "." + TOP_LEVEL.postalCode());
    }
}
