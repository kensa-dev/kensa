import { themes } from 'prism-react-renderer';
import type { PrismTheme } from 'prism-react-renderer';

// oneLight's token colours fail AA on its own background. Same hues, darkened until they
// reach 4.5:1 on the 8% black behind a highlighted line.
const darker: Record<string, string> = {
    'hsl(230, 4%, 64%)': 'hsl(230, 4%, 40%)',
    'hsl(35, 99%, 36%)': 'hsl(35, 99%, 29%)',
    'hsl(5, 74%, 59%)': 'hsl(5, 74%, 43%)',
    'hsl(119, 34%, 47%)': 'hsl(119, 34%, 33%)',
    'hsl(221, 87%, 60%)': 'hsl(221, 87%, 50%)',
    'hsl(198, 99%, 37%)': 'hsl(198, 99%, 30%)',
};

export const kensaLight: PrismTheme = {
    ...themes.oneLight,
    styles: themes.oneLight.styles.map(({ style, ...rest }) => ({
        ...rest,
        style: typeof style.color === 'string' && style.color in darker
            ? { ...style, color: darker[style.color] }
            : style,
    })),
};
