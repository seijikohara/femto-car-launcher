import { vi } from "vite-plus/test";
import type { PageReporter } from "../bridge";

// A page reporter of mocks, so a test reads what the page logged and sent the
// host.
export function fakeReporter() {
    return {
        log: vi.fn<PageReporter["log"]>(),
        report: vi.fn<PageReporter["report"]>(),
        reportErrorThrottled: vi.fn<PageReporter["reportErrorThrottled"]>(),
    };
}
