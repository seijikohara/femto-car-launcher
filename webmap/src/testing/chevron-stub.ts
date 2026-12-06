import { vi } from "vite-plus/test";

// The chevron's inline style, recording every property written: the test
// environment has no DOM, so each backend test builds its chevron element
// around this style.
export function chevronStyleStub() {
    const styleWrites: string[] = [];
    const style = {
        left: "50%",
        top: "50%",
        transform: "",
        transition: "",
        display: "none",
        setProperty: vi.fn<(name: string, value: string) => void>(),
        getPropertyValue: () => "",
    };
    return {
        style: new Proxy(style, {
            set(target, property, value) {
                styleWrites.push(String(property));
                return Reflect.set(target, property, value);
            },
        }),
        styleWrites,
    };
}
