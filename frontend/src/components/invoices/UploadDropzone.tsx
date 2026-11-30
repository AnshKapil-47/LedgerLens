import { useRef, useState } from "react";
import type { ChangeEvent, DragEvent } from "react";
import { FileText, Loader2, UploadCloud, X } from "lucide-react";
import { ApiError } from "../../services/apiClient";
import { uploadInvoicePdf } from "../../services/invoiceService";
import type { UploadInvoiceResponse } from "../../types";
import { formatFileSize } from "../../utils/format";

interface UploadDropzoneProps {
  onUploadSuccess: (response: UploadInvoiceResponse) => void;
}

export function UploadDropzone({ onUploadSuccess }: UploadDropzoneProps) {
  const inputRef = useRef<HTMLInputElement | null>(null);
  const [isDragging, setIsDragging] = useState(false);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState(0);

  const handleFile = (file: File | undefined) => {
    if (!file) return;
    const isPdf =
      file.type === "application/pdf" ||
      file.name.toLowerCase().endsWith(".pdf");

    if (!isPdf) {
      setSelectedFile(null);
      setError("Only PDF files (.pdf) are supported for invoice upload.");
      return;
    }

    setError(null);
    setSelectedFile(file);
  };

  const onDrop = (event: DragEvent<HTMLDivElement>) => {
    event.preventDefault();
    setIsDragging(false);
    handleFile(event.dataTransfer.files?.[0]);
  };

  const onFileChange = (event: ChangeEvent<HTMLInputElement>) => {
    handleFile(event.target.files?.[0]);
  };

  const handleUpload = async () => {
    if (!selectedFile || uploading) return;
    setUploading(true);
    setUploadProgress(0);
    setError(null);

    try {
      const response = await uploadInvoicePdf(selectedFile, setUploadProgress);
      onUploadSuccess(response);
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.code ? `[${err.code}] ${err.message}` : err.message);
      } else {
        setError("Failed to upload invoice PDF.");
      }
    } finally {
      setUploading(false);
    }
  };

  return (
    <div className="space-y-4">
      <div
        onDragOver={(e) => {
          e.preventDefault();
          setIsDragging(true);
        }}
        onDragLeave={() => setIsDragging(false)}
        onDrop={onDrop}
        className={`flex flex-col items-center justify-center rounded-xl border-2 border-dashed px-6 py-10 text-center transition-colors ${
          isDragging
            ? "border-blue-500 bg-blue-50/60"
            : "border-slate-300 bg-slate-50/60 hover:border-slate-400"
        }`}
      >
        <div className="flex h-12 w-12 items-center justify-center rounded-full bg-blue-50 text-blue-600">
          <UploadCloud className="h-6 w-6" />
        </div>
        <h3 className="mt-4 text-sm font-semibold text-slate-900">
          Drag and drop a vendor invoice PDF here
        </h3>
        <p className="mt-1 text-xs text-slate-500">
          Or select a PDF document from your computer to upload and extract.
        </p>

        <input
          ref={inputRef}
          type="file"
          accept=".pdf,application/pdf"
          onChange={onFileChange}
          className="hidden"
          aria-label="Select PDF invoice file"
        />

        <button
          type="button"
          onClick={() => inputRef.current?.click()}
          disabled={uploading}
          className="mt-5 inline-flex items-center rounded-lg border border-slate-300 bg-white px-4 py-2 text-xs font-medium text-slate-700 shadow-sm hover:bg-slate-50 disabled:opacity-50"
        >
          Select PDF File
        </button>

        <p className="mt-3 text-[11px] text-slate-400">
          Supported format: PDF (.pdf) • Max 20 MB • Max 25 pages
        </p>
      </div>

      {error && (
        <div className="rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-xs text-rose-700">
          {error}
        </div>
      )}

      {selectedFile && (
        <div className="space-y-3 rounded-lg border border-slate-200 bg-white px-4 py-3">
          <div className="flex items-center justify-between gap-3">
            <div className="flex items-center gap-3 min-w-0">
              <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-slate-100 text-slate-600">
                <FileText className="h-4 w-4" />
              </div>
              <div className="min-w-0">
                <p className="truncate text-sm font-medium text-slate-900">
                  {selectedFile.name}
                </p>
                <p className="text-xs text-slate-500">
                  {formatFileSize(selectedFile.size)}
                </p>
              </div>
            </div>
            <div className="flex items-center gap-2 shrink-0">
              <button
                type="button"
                onClick={() => void handleUpload()}
                disabled={uploading}
                className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3.5 py-2 text-xs font-medium text-white shadow-sm hover:bg-slate-800 disabled:opacity-50"
              >
                {uploading && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                {uploading ? `Uploading ${uploadProgress}%` : "Upload & Extract"}
              </button>
              {!uploading && (
                <button
                  type="button"
                  onClick={() => setSelectedFile(null)}
                  className="rounded p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-600"
                  aria-label="Clear selected file"
                >
                  <X className="h-4 w-4" />
                </button>
              )}
            </div>
          </div>

          {uploading && (
            <div className="h-1.5 w-full overflow-hidden rounded-full bg-slate-100">
              <div
                className="h-full bg-blue-600 transition-all duration-150"
                style={{ width: `${uploadProgress}%` }}
              />
            </div>
          )}
        </div>
      )}
    </div>
  );
}
