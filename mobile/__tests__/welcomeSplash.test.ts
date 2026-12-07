import { dark, light } from '../src/theme';
import SplashScreen from '../src/screens/SplashScreen';
import HomeScreen from '../src/screens/HomeScreen';

describe('mobile welcome home & animated splash', () => {
  test('exports SplashScreen and HomeScreen components', () => {
    expect(typeof SplashScreen).toBe('function');
    expect(typeof HomeScreen).toBe('function');
  });

  test('uses PrintFlow Atelier light and dark theme palette', () => {
    expect(light.bg).toBe('#f6f2eb');
    expect(light.accent).toBe('#e8590c');
    expect(dark.bg).toBe('#16130f');
    expect(dark.accent).toBe('#ff7a33');
  });
});
