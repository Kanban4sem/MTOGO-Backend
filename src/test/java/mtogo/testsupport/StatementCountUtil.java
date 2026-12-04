package mtogo.testsupport;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

/**
 * Counts the SQL statements Hibernate prepares, from the statistics the test
 * properties turn on. The statistics are shared by the whole context, so the
 * count includes every statement prepared while the action runs.
 */
public final class StatementCountUtil
{
    private StatementCountUtil()
    {
    }

    public static long countStatements(EntityManagerFactory entityManagerFactory, Runnable action)
    {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        action.run();
        return statistics.getPrepareStatementCount();
    }
}
