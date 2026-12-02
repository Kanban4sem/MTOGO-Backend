package mtogo.testsupport;

import org.springframework.test.context.TestContext;
import org.springframework.test.context.TestExecutionListener;

/**
 * Sets the fake address register back before each test, because test classes
 * share it through Spring's cached contexts.
 */
public class FakeAddressRegisterReset implements TestExecutionListener
{
    @Override
    public void beforeTestMethod(TestContext testContext)
    {
        if (testContext.hasApplicationContext())
        {
            testContext.getApplicationContext().getBeanProvider(FakeAddressRegister.class)
                    .ifAvailable(FakeAddressRegister::reset);
        }
    }
}
