package mtogo.feature.order.presentation.dto.response;

import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.data.domain.Page;

/**
 * One page of a list, as ADR-013 sets it. Spring's {@link Page} is never
 * serialized, so the API keeps its own 1-based page numbers.
 */
public record PageDTO<T>(List<T> items, @Schema(description = "The page number, from 1", example = "1") int page,
        @Schema(description = "The most items the page can hold", example = "10") int size,
        @Schema(description = "The number of items in the whole list", example = "42") long totalItems,
        @Schema(description = "The number of pages in the whole list", example = "5") int totalPages)
{
    /**
     * Builds the page from Spring's 0-based page and its items, already mapped. The
     * page may hold the ids of the items rather than the items themselves.
     */
    public static <T> PageDTO<T> of(Page<?> page, List<T> items)
    {
        return new PageDTO<>(items, page.getNumber() + 1, page.getSize(), page.getTotalElements(),
                page.getTotalPages());
    }
}
