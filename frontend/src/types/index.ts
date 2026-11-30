export type DecisionStatus = "PENDING" | "APPROVED" | "PENDING_REVIEW" | "REJECTED";

export interface HealthResponse {
  status: string;
  service: string;
  version: string;
  environment: string;
  demoMode?: boolean;
}

export interface ReadinessResponse {
  status: string;
  database: string;
  service: string;
  version: string;
}

export interface UploadInvoiceResponse {
  invoiceId: number;
  processingRunId: number;
  status: string;
  message: string;
}

export interface ProcessingRunStatusResponse {
  invoiceId: number;
  processingRunId: number;
  runNumber: number;
  status: "QUEUED" | "RUNNING" | "SUCCEEDED" | "FAILED" | "CANCELLED";
  currentStage: string | null;
  progressPercentage: number | null;
  startedAt: string | null;
  completedAt: string | null;
  errorCode: string | null;
  errorMessage: string | null;
}

export interface InvoiceLineItemResponse {
  id: number;
  lineNumber: number;
  itemCode: string | null;
  description: string | null;
  quantity: number | null;
  unitOfMeasure: string | null;
  unitPrice: number | null;
  taxRate: number | null;
  taxAmount: number | null;
  lineSubtotal: number | null;
  lineTotal: number | null;
}

export interface InvoiceDetailsResponse {
  id: number;
  invoiceNumber: string | null;
  normalizedInvoiceNumber: string | null;
  extractedVendorName: string | null;
  invoiceDate: string | null;
  dueDate: string | null;
  purchaseOrderReference: string | null;
  currencyCode: string | null;
  subtotalAmount: number | null;
  taxAmount: number | null;
  shippingAmount: number | null;
  discountAmount: number | null;
  totalAmount: number | null;
  processingStatus: string;
  decisionStatus: string;
  sourceFileName: string;
  fileSizeBytes: number;
  fileSha256: string;
  createdAt: string;
  updatedAt: string;
  items: InvoiceLineItemResponse[];
}

export interface ExtractedFieldDto {
  fieldName: string;
  rawValue: string | null;
  normalizedValue: string | null;
  confidenceScore: number | null;
  extractionMethod: string;
  sourcePage: number | null;
  evidenceQuote: string | null;
  evidenceVerified: boolean;
  fieldStatus: string;
}

export interface ExtractedItemDto {
  lineNumber: number;
  description: string | null;
  itemCode: string | null;
  quantity: number | null;
  unitOfMeasure: string | null;
  unitPrice: number | null;
  taxRate: number | null;
  taxAmount: number | null;
  lineSubtotal: number | null;
  lineTotal: number | null;
  confidenceScore: number | null;
  sourcePage: number | null;
  evidenceQuote: string | null;
}

export interface InvoiceExtractionResponse {
  invoiceId: number;
  processingRunId: number;
  extractionId: number;
  extractionStatus: string;
  aiProvider: string | null;
  aiModel: string | null;
  extractorVersion: string | null;
  promptVersion: string | null;
  overallConfidence: number | null;
  errorCode: string | null;
  errorMessage: string | null;
  startedAt: string | null;
  completedAt: string | null;
  fields: ExtractedFieldDto[];
  items: ExtractedItemDto[];
}

export interface MatchedVendorDto {
  id: number;
  vendorCode: string | null;
  legalName: string;
  displayName: string | null;
}

export interface HeaderMatchDto {
  matchId: number;
  purchaseOrderId: number;
  poNumber: string;
  matchStatus: string;
  matchingMethod: string;
  matchScore: number | null;
  matchedAmount: number;
  explanation: string | null;
}

export interface LineItemMatchDto {
  matchId: number;
  invoiceItemId: number;
  invoiceLineNumber: number;
  purchaseOrderItemId: number;
  poLineNumber: number;
  poNumber: string;
  matchStatus: string;
  matchingMethod: string;
  matchScore: number | null;
  matchedQuantity: number;
  matchedAmount: number;
  explanation: string | null;
}

export interface UnmatchedLineItemDto {
  invoiceItemId: number;
  lineNumber: number;
  itemCode: string | null;
  description: string | null;
  reason: string;
}

export interface MatchingResponse {
  invoiceId: number;
  vendorIdentificationStatus: string;
  matchedVendor: MatchedVendorDto | null;
  referencedPoNumber: string | null;
  headerMatchingStatus: string;
  headerExplanation: string | null;
  purchaseOrderMatches: HeaderMatchDto[];
  lineItemMatches: LineItemMatchDto[];
  unmatchedItems: UnmatchedLineItemDto[];
}

export interface ValidationCheckDto {
  checkCode: string;
  checkName: string;
  result: "PASSED" | "FAILED" | "WARNING" | "SKIPPED";
  severity: "INFO" | "WARNING" | "ERROR" | "CRITICAL";
  expectedValue: string | null;
  actualValue: string | null;
  message: string | null;
  evidence: Record<string, unknown> | null;
}

export interface ValidationResponse {
  invoiceId: number;
  processingRunId: number;
  decisionStatus: "PENDING" | "APPROVED" | "PENDING_REVIEW" | "REJECTED";
  decisionReasons: string[];
  evaluatedAt: string;
  summary: { passed: number; failed: number; warnings: number; skipped: number };
  passedChecks: ValidationCheckDto[];
  failedChecks: ValidationCheckDto[];
  warningChecks: ValidationCheckDto[];
  skippedChecks: ValidationCheckDto[];
}

// ---------------------------------------------------------------- Phase 6: review

export interface ReviewQueueItem {
  invoiceId: number;
  invoiceNumber: string | null;
  vendorName: string | null;
  totalAmount: number | null;
  currencyCode: string | null;
  processingStatus: string;
  decisionStatus: DecisionStatus;
  uploadedAt: string;
}

export interface ReviewQueuePage {
  content: ReviewQueueItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  pendingReviewCount: number;
}

export interface CorrectionRecord {
  id: number;
  fieldName: string;
  invoiceItemId: number | null;
  originalValue: string | null;
  correctedValue: string | null;
  reason: string;
  correctedByUserId: number;
  correctedAt: string;
}

export interface ReviewHistoryItem {
  id: number;
  actionType: string;
  reviewerUserId: number | null;
  reviewerName: string;
  reviewerUsername: string | null;
  previousDecision: string | null;
  newDecision: string | null;
  automatedDecision: string | null;
  comment: string | null;
  correctedFields: CorrectionRecord[];
  createdAt: string;
}

export interface ReviewVendorInfo {
  id: number;
  vendorCode: string;
  legalName: string;
  displayName: string | null;
  status: string;
}

export interface ReviewDetailResponse {
  invoice: InvoiceDetailsResponse;
  vendor: ReviewVendorInfo | null;
  originalExtraction: InvoiceExtractionResponse | null;
  documentUrl: string;
  matching: MatchingResponse;
  validation: ValidationResponse | null;
  currentDecision: DecisionStatus;
  automatedDecision: string | null;
  requiresRevalidation: boolean;
  corrections: CorrectionRecord[];
  history: ReviewHistoryItem[];
}

export interface DecisionResponse {
  invoiceId: number;
  previousDecision: string;
  decisionStatus: DecisionStatus;
  actionType: string;
  reviewActionId: number;
  performedBy: string;
  performedAt: string;
}

export interface CorrectionRequestBody {
  fieldName: string;
  invoiceItemId?: number | null;
  correctedValue: string;
  reason: string;
}

export interface CorrectionResponse {
  correction: CorrectionRecord;
  decisionStatus: DecisionStatus;
  requiresRevalidation: boolean;
}

// ---------------------------------------------------------------- Phase 7: dashboard

export interface DashboardFilters {
  from: string; // yyyy-MM-dd, empty = server default
  to: string;
  vendorId: string; // empty = all
  decisionStatus: DecisionStatus | "";
}

export interface AppliedFilters {
  from: string;
  to: string;
  vendorId: number | null;
  decisionStatus: string | null;
  timezone: string;
}

export interface CurrencyTotal {
  currency: string;
  invoiceCount: number;
  totalAmount: number;
  approvedAmount: number;
}

export interface DashboardSummary {
  filters: AppliedFilters;
  totalInvoices: number;
  approved: number;
  pendingReview: number;
  rejected: number;
  notYetDecided: number;
  processingFailures: number;
  invoicesWithoutAmount: number;
  valueByCurrency: CurrencyTotal[];
}

export interface DecisionBucket {
  decision: string;
  label: string;
  count: number;
  percentOfTotal: number;
}

export interface DecisionAnalytics {
  filters: AppliedFilters;
  totalInvoices: number;
  decidedInvoices: number;
  approved: number;
  pendingReview: number;
  rejected: number;
  notYetDecided: number;
  approvalPercentage: number | null;
  distribution: DecisionBucket[];
  approvalDefinition: string;
}

export interface TrendPoint {
  date: string;
  uploaded: number;
  approved: number;
  rejected: number;
  pendingReview: number;
}

export interface TrendsResponse {
  filters: AppliedFilters;
  totalUploaded: number;
  points: TrendPoint[];
}

export interface ProcessingAnalytics {
  filters: AppliedFilters;
  invoicesWithRuns: number;
  totalRuns: number;
  succeeded: number;
  failed: number;
  cancelled: number;
  queued: number;
  running: number;
  runsWithDuration: number;
  averageDurationSeconds: number | null;
  successRatePercent: number | null;
  failureRatePercent: number | null;
  definition: string;
}

export interface ExceptionCode {
  code: string;
  explanation: string;
  failed: number;
  warnings: number;
  missingData: number;
  invoicesAffected: number;
}

export interface ProcessingFailure {
  runId: number;
  invoiceId: number;
  invoiceNumber: string | null;
  sourceFileName: string;
  runNumber: number;
  errorCode: string | null;
  explanation: string;
  occurredAt: string;
}

export interface ExceptionsResponse {
  filters: AppliedFilters;
  evaluatedInvoices: number;
  affectedInvoices: number;
  failedChecks: number;
  warningChecks: number;
  missingDataChecks: number;
  topCodes: ExceptionCode[];
  recentFailures: ProcessingFailure[];
  definition: string;
}

export interface RecentInvoice {
  invoiceId: number;
  invoiceNumber: string | null;
  vendorName: string | null;
  totalAmount: number | null;
  currencyCode: string | null;
  processingStatus: string;
  decisionStatus: DecisionStatus;
  uploadedAt: string;
}

export interface RecentInvoicesResponse {
  filters: AppliedFilters;
  search: string | null;
  sort: "asc" | "desc";
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  content: RecentInvoice[];
}

export interface VendorOption {
  id: number;
  name: string;
}

// ---- list endpoints (invoice history, processing runs, vendors, purchase orders) ----

export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export type ProcessingStatus = "NOT_STARTED" | "QUEUED" | "IN_PROGRESS" | "COMPLETED" | "FAILED";

export interface InvoiceSummary {
  id: number;
  invoiceNumber: string | null;
  vendorId: number | null;
  vendorName: string | null;
  invoiceDate: string | null;
  currencyCode: string | null;
  totalAmount: number | null;
  processingStatus: ProcessingStatus;
  decisionStatus: DecisionStatus;
  sourceFileName: string;
  uploadedAt: string;
  failureCode: string | null;
}

export interface ProcessingRunSummary {
  runId: number;
  invoiceId: number;
  runNumber: number;
  sourceFileName: string;
  status: string;
  currentStage: string | null;
  startedAt: string | null;
  completedAt: string | null;
  createdAt: string;
  errorCode: string | null;
}

export type VendorStatus = "ACTIVE" | "INACTIVE" | "BLOCKED" | "PENDING";

export interface Vendor {
  id: number;
  vendorCode: string | null;
  legalName: string;
  displayName: string | null;
  email: string | null;
  phone: string | null;
  taxIdentifier: string | null;
  countryCode: string | null;
  status: VendorStatus;
  createdAt: string;
}

export interface CreateVendorRequest {
  legalName: string;
  vendorCode?: string;
  email?: string;
  phone?: string;
  taxIdentifier?: string;
  countryCode?: string;
  status?: VendorStatus;
}

export interface PurchaseOrderSummary {
  id: number;
  poNumber: string;
  vendorId: number;
  vendorName: string;
  poDate: string;
  currencyCode: string;
  totalAmount: number;
  status: string;
  itemCount: number;
}

export interface PurchaseOrderItem {
  id: number;
  lineNumber: number;
  itemCode: string | null;
  description: string;
  quantity: number;
  unitOfMeasure: string | null;
  unitPrice: number;
  taxRate: number;
  taxAmount: number;
  lineSubtotal: number;
  lineTotal: number;
}

export interface PurchaseOrderDetail {
  id: number;
  poNumber: string;
  vendorId: number;
  vendorName: string;
  poDate: string;
  expectedDeliveryDate: string | null;
  currencyCode: string;
  status: string;
  subtotalAmount: number;
  taxAmount: number;
  shippingAmount: number;
  discountAmount: number;
  totalAmount: number;
  notes: string | null;
  createdAt: string;
  items: PurchaseOrderItem[];
}

export interface CreatePurchaseOrderItemRequest {
  description: string;
  itemCode?: string;
  quantity: number;
  unitOfMeasure?: string;
  unitPrice: number;
  taxRate?: number;
}

export interface CreatePurchaseOrderRequest {
  vendorId: number;
  poNumber: string;
  poDate: string;
  expectedDeliveryDate?: string;
  currencyCode: string;
  status: "DRAFT" | "ISSUED";
  shippingAmount?: number;
  discountAmount?: number;
  expectedTotal?: number;
  notes?: string;
  items: CreatePurchaseOrderItemRequest[];
}
