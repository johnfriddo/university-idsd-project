package it.unict.isd.solar.api;

import it.unict.isd.solar.batch.BatchProcessor;
import it.unict.isd.solar.dto.BatchRequestDto;
import it.unict.isd.solar.dto.BatchResponseDto;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoint of the Request Batch: many suggestions with one HTTP call (UC7). */
@RestController
@RequestMapping("/api/batch")
public class BatchController {

    private final BatchProcessor processor;

    public BatchController(BatchProcessor processor) {
        this.processor = processor;
    }

    @PostMapping
    public BatchResponseDto process(@Valid @RequestBody BatchRequestDto batch) {
        return processor.process(batch);
    }
}
