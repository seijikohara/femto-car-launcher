import { useMemo } from "react";
import {
    Select,
    SelectContent,
    SelectItem,
    SelectTrigger,
    SelectValue,
} from "@/components/ui/select";
import { ToggleGroup, ToggleGroupItem } from "@/components/ui/toggle-group";
import type { Axis, SiteManifest } from "./manifest";
import { parseState, serializeState, type ViewState } from "./matrix";

export interface StateProps {
    manifest: SiteManifest;
    state: ViewState;
    update: (manifest: SiteManifest, next: ViewState) => void;
}

function AxisSelect({
    id,
    label,
    value,
    axes,
    onChange,
}: {
    id: string;
    label: string;
    value: string;
    axes: Axis[];
    onChange: (axisId: string) => void;
}) {
    // Select.Value only resolves a value to its label through the `items`
    // map (or `itemToStringLabel`) — merely rendering SelectItem children
    // feeds the popup's own list and selection, not the trigger's label
    // lookup, so without this the trigger displays the raw axis id.
    const items = useMemo(
        () => Object.fromEntries(axes.map((axis) => [axis.id, axis.label])),
        [axes],
    );

    return (
        <div className="grid gap-1.5">
            <label htmlFor={id} className="text-sm font-medium">
                {label}
            </label>
            <Select
                value={value}
                onValueChange={(next) => next && onChange(next)}
                items={items}
            >
                <SelectTrigger id={id} className="w-44" aria-label={label}>
                    <SelectValue />
                </SelectTrigger>
                <SelectContent>
                    {axes.map((axis) => (
                        <SelectItem key={axis.id} value={axis.id}>
                            {axis.label}
                        </SelectItem>
                    ))}
                </SelectContent>
            </Select>
        </div>
    );
}

/**
 * A ToggleGroup that always keeps one item pressed. A single-select
 * ToggleGroup lets the user un-press the active item (`next` becomes `[]`);
 * that case is ignored so one value stays selected at all times.
 */
export function SingleToggleGroup({
    label,
    items,
    value,
    onChange,
}: {
    label: string;
    items: readonly { id: string; label: string }[];
    value: string;
    onChange: (id: string) => void;
}) {
    return (
        <ToggleGroup
            variant="outline"
            value={[value]}
            onValueChange={(next) => {
                const [chosen] = next;
                if (chosen) onChange(chosen);
            }}
            aria-label={label}
        >
            {items.map((item) => (
                <ToggleGroupItem key={item.id} value={item.id}>
                    {item.label}
                </ToggleGroupItem>
            ))}
        </ToggleGroup>
    );
}

/**
 * The Rows/Columns selects and the fixed-axis toggle groups. Returns bare
 * fieldsets (no wrapping row) so the caller can lay them out in the same
 * flex toolbar as the build-channel switch.
 */
export function Controls({ manifest, state, update }: StateProps) {
    const fixedAxes = manifest.axes.filter(
        (axis) => axis.id !== state.rows && axis.id !== state.cols,
    );

    const setAxis = (which: "rows" | "cols", axisId: string) => {
        const other = which === "rows" ? state.cols : state.rows;
        // Picking the other axis swaps them instead of collapsing the matrix.
        const next =
            axisId === other
                ? { rows: state.cols, cols: state.rows }
                : { rows: state.rows, cols: state.cols, [which]: axisId };
        update(
            manifest,
            parseState(
                serializeState({ ...state, ...next, open: null }, manifest),
                manifest,
            ),
        );
    };

    return (
        <>
            <AxisSelect
                id="catalog-rows"
                label="Rows"
                value={state.rows}
                axes={manifest.axes}
                onChange={(id) => setAxis("rows", id)}
            />
            <AxisSelect
                id="catalog-cols"
                label="Columns"
                value={state.cols}
                axes={manifest.axes}
                onChange={(id) => setAxis("cols", id)}
            />
            {fixedAxes.map((axis) => (
                <fieldset key={axis.id} className="grid gap-1.5">
                    <legend className="text-sm font-medium">
                        {axis.label}
                    </legend>
                    <SingleToggleGroup
                        label={axis.label}
                        items={axis.values}
                        value={state.fixed[axis.id] ?? axis.values[0].id}
                        onChange={(chosen) =>
                            update(manifest, {
                                ...state,
                                fixed: {
                                    ...state.fixed,
                                    [axis.id]: chosen,
                                },
                                open: null,
                            })
                        }
                    />
                </fieldset>
            ))}
        </>
    );
}
