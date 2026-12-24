package vn.edu.tmdt.ai.config;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;
import vn.edu.tmdt.ai.ingest.IngestService;

/**
 * On startup, in the background: seeds policy documents when the table is empty, then rebuilds the
 * index. The previous index stays in use until the catalog answers.
 */
@Component
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);
    private static final Duration FIRST_RETRY = Duration.ofSeconds(5);
    private static final Duration MAX_RETRY = Duration.ofSeconds(60);
    /** The catalog serves requests before its demo seeding finishes, so look again a few times. */
    private static final int MAX_INCOMPLETE_RUNS = 12;

    private final IngestService ingest;

    public DataInitializer(IngestService ingest) {
        this.ingest = ingest;
    }

    @Override
    public void run(ApplicationArguments args) {
        // Seeding is idempotent, so it is safe inside the retried unit; it always precedes the reindex.
        Mono.defer(() -> ingest.seedDocumentsIfEmpty().then(ingest.reindex()))
                .retryWhen(Retry.backoff(Long.MAX_VALUE, FIRST_RETRY).maxBackoff(MAX_RETRY))
                .repeatWhen(completed -> completed.delayElements(FIRST_RETRY))
                .takeUntil(IngestService.Summary::complete)
                .take(MAX_INCOMPLETE_RUNS)
                .subscribe(
                        summary -> log.info("AI service san sang: {} chunk, provider={}",
                                summary.chunks(), ingest.provider()),
                        error -> log.error("Khoi tao du lieu AI that bai: {}", error.getMessage(), error));
    }
}
