import {describe, expect, it} from 'vitest';
import {renderToStaticMarkup} from 'react-dom/server';
import {NotesCard} from './NotesCard';

const render = (notes: string) =>
    renderToStaticMarkup(<NotesCard notes={notes}/>).replace(/ class="[^"]*"/g, '');

describe('NotesCard inline code', () => {
    it('renders in a paragraph', () => {
        expect(render('Status is `ACKNOWLEDGED` first')).toContain('Status is <code>ACKNOWLEDGED</code> first');
    });

    it('renders in table headers and cells', () => {
        const html = render('| Field | `status` |\n|---|---|\n| Value | `ACKNOWLEDGED` |');

        expect(html).toContain('<th><code>status</code></th>');
        expect(html).toContain('<td><code>ACKNOWLEDGED</code></td>');
    });

    it('leaves markdown inside backticks as typed', () => {
        expect(render('`**a** __b__ ~~c~~ *d* [e](#f)`')).toContain('<code>**a** __b__ ~~c~~ *d* [e](#f)</code>');
    });

    it.each([
        ['**uses `a**b` here**', '<strong>uses <code>a**b</code> here</strong>'],
        ['*uses `a*b` here*', '<em>uses <code>a*b</code> here</em>'],
        ['__uses `a__b` here__', '<u>uses <code>a__b</code> here</u>'],
        ['~~uses `a~~b` here~~', '<s>uses <code>a~~b</code> here</s>'],
        ['[uses `a[0]`](#method)', '<button type="button">uses <code>a[0]</code></button>'],
    ])('keeps code whole inside other formatting: %s', (notes, expected) => {
        expect(render(notes)).toContain(expected);
    });

    it('leaves an unmatched backtick as typed', () => {
        expect(render('a ` b\nc ` d')).toContain('a ` b<br/>c ` d');
    });
});
