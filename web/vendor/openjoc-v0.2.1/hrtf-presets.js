// pattern: Functional Core
export const HRTF_IMPORT_OPTION = {
    id: 'choose-custom-sofa',
    label: 'Custom SOFA…',
};
export const HRTF_PRESET_OPTIONS = [
    { id: 'sadie-ii-d1-ku100', label: 'SADIE II — KU100' },
    { id: 'sadie-ii-d2-kemar', label: 'SADIE II — KEMAR' },
];
export const HRTF_SELECTION_OPTIONS = [
    ...HRTF_PRESET_OPTIONS,
    { id: 'custom-sofa', label: 'Custom SOFA' },
];
export const DEFAULT_HRTF_PRESET = 'sadie-ii-d1-ku100';
/** Immutable release identity shared by the built-in .ojhrtf manifest and cache. */
export const HRTF_ASSET_VERSION = 'openjoc-hrtf-v2.0.0';
const HRTF_ASSET_METADATA = {
    'sadie-ii-d1-ku100': {
        fileName: 'sadie-ii-d1-ku100.ojhrtf',
        byteLength: 18_374_724,
        sha256: '78d048a68f84d34051578c262e401e35baa0e718901f85349afe0232f985d4df',
    },
    'sadie-ii-d2-kemar': {
        fileName: 'sadie-ii-d2-kemar.ojhrtf',
        byteLength: 18_374_724,
        sha256: 'b2f42ca2ce9ef2dfa7e3eff263543c4f306d0ac95bd684cf5ca344c88d6bd461',
    },
};
export function hrtfAssetMetadata(preset) {
    return HRTF_ASSET_METADATA[preset];
}
export function isHrtfPreset(value) {
    return HRTF_PRESET_OPTIONS.some((option) => option.id === value);
}
export function normalizeHrtfPreset(value) {
    return isHrtfPreset(value) ? value : DEFAULT_HRTF_PRESET;
}
export function isHrtfSelection(value) {
    return HRTF_SELECTION_OPTIONS.some((option) => option.id === value);
}
export function normalizeHrtfSelection(value) {
    return isHrtfSelection(value) ? value : DEFAULT_HRTF_PRESET;
}
export function hrtfPresetLabel(value) {
    return HRTF_PRESET_OPTIONS.find((option) => option.id === value)?.label ?? 'SADIE II — KU100';
}
export function hrtfSelectionLabel(value) {
    return HRTF_SELECTION_OPTIONS.find((option) => option.id === value)?.label ?? 'SADIE II — KU100';
}
export function hrtfRendererCacheKey(selection, revision) {
    return selection === 'custom-sofa' ? `${selection}:${revision ?? 'missing'}` : selection;
}
export function resolveCustomSofaRevision(activeRevision, lastRevision) {
    if (isSha256Revision(activeRevision))
        return activeRevision;
    return isSha256Revision(lastRevision) ? lastRevision : null;
}
function isSha256Revision(value) {
    return typeof value === 'string' && /^[0-9a-f]{64}$/.test(value);
}
