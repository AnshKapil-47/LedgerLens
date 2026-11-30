package com.ledgerlens.review;

import com.ledgerlens.enums.InvoiceDecisionStatus;
import com.ledgerlens.review.ReviewDtos.ApproveRequest;
import com.ledgerlens.review.ReviewDtos.CorrectionRequest;
import com.ledgerlens.review.ReviewDtos.CorrectionResponse;
import com.ledgerlens.review.ReviewDtos.DecisionResponse;
import com.ledgerlens.review.ReviewDtos.HistoryItem;
import com.ledgerlens.review.ReviewDtos.OverrideRequest;
import com.ledgerlens.review.ReviewDtos.QueuePage;
import com.ledgerlens.review.ReviewDtos.RejectRequest;
import com.ledgerlens.review.ReviewDtos.ReviewDetailResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public showcase review endpoints. All actions are attributed to "Public Demo Visitor".
 */
@RestController
@RequestMapping("/api/v1/reviews")
public class ReviewController {

    private final ReviewQueryService queryService;
    private final ReviewWorkflowService workflowService;

    public ReviewController(ReviewQueryService queryService, ReviewWorkflowService workflowService) {
        this.queryService = queryService;
        this.workflowService = workflowService;
    }

    @GetMapping("/queue")
    public ResponseEntity<QueuePage> queue(
            @RequestParam(required = false) InvoiceDecisionStatus decision,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "desc") String sort) {
        return ResponseEntity.ok(queryService.queue(decision, search, page, size, !"asc".equalsIgnoreCase(sort)));
    }

    @GetMapping("/{invoiceId}")
    public ResponseEntity<ReviewDetailResponse> detail(@PathVariable Long invoiceId) {
        return ResponseEntity.ok(queryService.getReview(invoiceId));
    }

    @GetMapping("/{invoiceId}/history")
    public ResponseEntity<List<HistoryItem>> history(@PathVariable Long invoiceId) {
        return ResponseEntity.ok(queryService.getHistory(invoiceId));
    }

    @PatchMapping("/{invoiceId}/fields")
    public ResponseEntity<CorrectionResponse> correct(@PathVariable Long invoiceId,
                                                      @Valid @RequestBody CorrectionRequest request) {
        return ResponseEntity.ok(workflowService.correctField(invoiceId, request));
    }

    @PostMapping("/{invoiceId}/approve")
    public ResponseEntity<DecisionResponse> approve(@PathVariable Long invoiceId,
                                                    @Valid @RequestBody(required = false) ApproveRequest request) {
        return ResponseEntity.ok(workflowService.approve(invoiceId, request == null ? null : request.comment()));
    }

    @PostMapping("/{invoiceId}/reject")
    public ResponseEntity<DecisionResponse> reject(@PathVariable Long invoiceId,
                                                   @Valid @RequestBody RejectRequest request) {
        return ResponseEntity.ok(workflowService.reject(invoiceId, request.reason()));
    }

    @PostMapping("/{invoiceId}/override")
    public ResponseEntity<DecisionResponse> override(@PathVariable Long invoiceId,
                                                     @Valid @RequestBody OverrideRequest request) {
        return ResponseEntity.ok(workflowService.override(invoiceId, request.targetDecision(), request.reason()));
    }
}
