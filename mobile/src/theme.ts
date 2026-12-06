import { useColorScheme } from 'react-native';
export const light = { bg: '#f6f2eb', surface: '#fffdf9', surface2: '#efe8db', ink: '#1f1b16', text2: '#6b6258', line: '#e3d9c8', accent: '#e8590c', accentText: '#ffffff', ok: '#1f9d55', warn: '#b7791f', bad: '#c92a2a' };
export const dark = { bg: '#16130f', surface: '#211d18', surface2: '#2b2620', ink: '#f4efe6', text2: '#b4aa9a', line: '#3a342b', accent: '#ff7a33', accentText: '#1b1208', ok: '#37c778', warn: '#e0a63c', bad: '#ff6b6b' };
export type Theme = typeof light;
export const useTheme = (): Theme => (useColorScheme() === 'dark' ? dark : light);
