import { Navigate, Route, Routes } from "react-router-dom";
import { AppLayout } from "../layouts/AppLayout";
import { DashboardPage } from "../pages/DashboardPage";
import { InvoiceDetailsPage } from "../pages/InvoiceDetailsPage";
import { InvoicesPage } from "../pages/InvoicesPage";
import { ProcessingHistoryPage } from "../pages/ProcessingHistoryPage";
import { PurchaseOrderDetailsPage } from "../pages/PurchaseOrderDetailsPage";
import { PurchaseOrderFormPage } from "../pages/PurchaseOrderFormPage";
import { PurchaseOrdersPage } from "../pages/PurchaseOrdersPage";
import { ReviewPage } from "../pages/ReviewPage";
import { ReviewQueuePage } from "../pages/ReviewQueuePage";
import { SettingsPage } from "../pages/SettingsPage";
import { UploadInvoicePage } from "../pages/UploadInvoicePage";
import { VendorsPage } from "../pages/VendorsPage";

export function AppRoutes() {
  return (
    <Routes>
      <Route element={<AppLayout />}>
        <Route path="/" element={<DashboardPage />} />
        <Route path="/reviews" element={<ReviewQueuePage />} />
        <Route path="/reviews/:invoiceId" element={<ReviewPage />} />
        <Route path="/invoices" element={<InvoicesPage />} />
        <Route path="/invoices/:invoiceId" element={<InvoiceDetailsPage />} />
        <Route path="/upload" element={<UploadInvoicePage />} />
        <Route path="/purchase-orders" element={<PurchaseOrdersPage />} />
        <Route path="/purchase-orders/new" element={<PurchaseOrderFormPage />} />
        <Route path="/purchase-orders/:poId" element={<PurchaseOrderDetailsPage />} />
        <Route path="/vendors" element={<VendorsPage />} />
        <Route path="/history" element={<ProcessingHistoryPage />} />
        <Route path="/settings" element={<SettingsPage />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  );
}
