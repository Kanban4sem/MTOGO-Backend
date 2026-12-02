package mtogo.testsupport;

import mtogo.feature.address.domain.IAddressRegister;
import mtogo.feature.address.domain.RegisterAnswer;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Stands in for the address register in every Spring test, so no test calls the
 * real API. It answers what the test sets up, and "not checked" otherwise, like
 * a backend without a key. {@code FakeAddressRegisterReset} sets it back before
 * each test.
 */
@Primary
@Component
public class FakeAddressRegister implements IAddressRegister
{
    public static final String REGISTER_CITY = "Register City";
    public static final String OTHER_POSTAL_CODE = "2100";

    public enum Answer
    {
        MATCHED, OTHER_POSTAL_CODE, UNKNOWN, UNAVAILABLE, NOT_CHECKED
    }

    // Endpoint tests call the fake from the server's threads.
    private volatile Answer answer = Answer.NOT_CHECKED;

    public void answer(Answer answer)
    {
        this.answer = answer;
    }

    public void reset()
    {
        answer = Answer.NOT_CHECKED;
    }

    @Override
    public RegisterAnswer checkDeliveryAddress(String street, String postalCode, String city)
    {
        return answerFor(postalCode);
    }

    @Override
    public RegisterAnswer checkPostalCode(String postalCode)
    {
        return answerFor(postalCode);
    }

    private RegisterAnswer answerFor(String postalCode)
    {
        return switch (answer)
        {
            case MATCHED -> new RegisterAnswer.Matched(postalCode, REGISTER_CITY);
            case OTHER_POSTAL_CODE -> new RegisterAnswer.Matched(OTHER_POSTAL_CODE, REGISTER_CITY);
            case UNKNOWN -> new RegisterAnswer.Unknown();
            case UNAVAILABLE -> new RegisterAnswer.Unavailable("test");
            case NOT_CHECKED -> new RegisterAnswer.NotChecked();
        };
    }
}
