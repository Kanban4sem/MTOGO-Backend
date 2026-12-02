package mtogo.feature.address.domain;

/**
 * The address register's answer to a check.
 */
public sealed interface RegisterAnswer
{
    /**
     * The register knows the address or postal code. {@code city} is the register's
     * name for {@code postalCode}.
     */
    record Matched(String postalCode, String city) implements RegisterAnswer
    {
    }

    /**
     * The register answered that no such address or postal code exists.
     */
    record Unknown() implements RegisterAnswer
    {
    }

    /**
     * The register didn't answer in time, answered with an error or refused the
     * call. {@code reason} is safe to log: it never holds the key or the address.
     */
    record Unavailable(String reason) implements RegisterAnswer
    {
    }

    /**
     * The register check is off, because the backend has no API key.
     */
    record NotChecked() implements RegisterAnswer
    {
    }
}
