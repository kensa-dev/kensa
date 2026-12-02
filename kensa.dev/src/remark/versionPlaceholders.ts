import { visit } from 'unist-util-visit';
import type { Plugin } from 'unified';
import type { Code, InlineCode, Root } from 'mdast';

export interface VersionPlaceholderOptions {
    kensaVersion: string;
    kensaPluginVersion: string;
}

const versionPlaceholders: Plugin<[VersionPlaceholderOptions], Root> = ({ kensaVersion, kensaPluginVersion }) => {
    const substitute = (text: string): string =>
        text
            .replaceAll('<plugin-version>', kensaPluginVersion)
            .replaceAll('<kensa-core-version>', kensaVersion)
            .replaceAll('kensa-bom:<version>', `kensa-bom:${kensaVersion}`);

    return (tree) => {
        visit(tree, ['code', 'inlineCode'], (node) => {
            const literal = node as Code | InlineCode;
            literal.value = substitute(literal.value);
        });
    };
};

export default versionPlaceholders;
