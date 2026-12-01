package mtogo.server;

import mtogo.config.AppProperties;
import mtogo.feature.user.domain.UserSeedService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

// Seeds the seeded users and, in the demo profile, the demo data after every bean
// exists, so after Flyway has migrated and JPA has started, and before the web
// server accepts requests. A Flyway callback cannot seed through the
// repositories, because Flyway runs before JPA starts. A failure stops startup.
// The demo data needs the seeded users, so it is seeded right after them: Spring
// calls SmartInitializingSingleton beans in registration order and ignores @Order.
@Component
public class SeedInitializer implements SmartInitializingSingleton
{
    private final UserSeedService seedService;
    private final ObjectProvider<DemoDataSeedService> demoDataSeedService;
    private final AppProperties appProperties;

    public SeedInitializer(UserSeedService seedService, ObjectProvider<DemoDataSeedService> demoDataSeedService,
            AppProperties appProperties)
    {
        this.seedService = seedService;
        this.demoDataSeedService = demoDataSeedService;
        this.appProperties = appProperties;
    }

    @Override
    public void afterSingletonsInstantiated()
    {
        seedService.seed(appProperties.seed());
        demoDataSeedService.ifAvailable(demoData -> demoData.seed(appProperties.seed()));
    }
}
