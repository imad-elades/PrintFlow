import React, { useEffect, useState } from 'react';
import { useColorScheme } from 'react-native';
import { NavigationContainer, DefaultTheme, DarkTheme } from '@react-navigation/native';
import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import { createNativeStackNavigator } from '@react-navigation/native-stack';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { StatusBar } from 'expo-status-bar';
import { Ionicons } from '@expo/vector-icons';
import { AuthProvider, useAuth } from './src/auth';
import { BiometricGate } from './src/biometric';
import { CartProvider, useCart } from './src/cart';
import { bindAuth } from './src/api';
import { useTheme } from './src/theme';
import HomeScreen from './src/screens/HomeScreen';
import LoginScreen from './src/screens/LoginScreen';
import { withScreenFade } from './src/motion';
import SplashScreen from './src/screens/SplashScreen';
import { ShopScreen, ProductScreen } from './src/screens/ShopScreen';
import CartScreen from './src/screens/CartScreen';
import { MyOrdersScreen, OrderDetailScreen, PayScreen } from './src/screens/OrdersScreen';
import { DashboardScreen } from './src/screens/DashboardScreen';
import { StaffOrdersScreen, PaymentsStaffScreen, WorkshopScreen } from './src/screens/StaffScreens';
import ProfileScreen from './src/screens/ProfileScreen';
import { NotificationsProvider, NotificationsScreen, useCounters } from './src/notifications';
import { MessagesScreen } from './src/screens/MessagesScreen';
import { AgileScreen } from './src/screens/AgileScreen';
import { PlanningScreen } from './src/screens/PlanningScreen';
import { DocumentsScreen } from './src/screens/DocumentsScreen';
import { QualityScreen, StockMovesScreen, MaintenanceScreen } from './src/screens/RoleScreens';
import { AdminScreen } from './src/screens/AdminScreen';
import { MoreScreen } from './src/screens/MoreScreen';
import { layoutFor, MODULES, Mod } from './src/roles';

const Tab = createBottomTabNavigator(); const Stack = createNativeStackNavigator();
const icon = (g: React.ComponentProps<typeof Ionicons>['name']) => ({ color, size }: { focused: boolean; color: string; size: number }) => <Ionicons name={g} size={size} color={color} />;

function ShopStack() { return <Stack.Navigator screenOptions={{ headerShown: false }}><Stack.Screen name="Shop" component={ShopScreen} /><Stack.Screen name="Product" component={ProductScreen} options={{ headerShown: true, title: 'Produit', headerBackTitle: 'Boutique' }} /></Stack.Navigator>; }
function OrdersStack() { return <Stack.Navigator screenOptions={{ headerShown: false }}><Stack.Screen name="MyOrders" component={MyOrdersScreen} /><Stack.Screen name="OrderDetail" component={OrderDetailScreen} options={{ headerShown: true, title: 'Commande' }} /><Stack.Screen name="Pay" component={PayScreen} options={{ headerShown: true, title: 'Paiement' }} /></Stack.Navigator>; }

function CustomerTabs() {
  const { lines } = useCart(); const t = useTheme(); const c = useCounters();
  return <Tab.Navigator screenOptions={{ headerShown: false, tabBarActiveTintColor: t.accent, tabBarStyle: { backgroundColor: t.surface, borderTopColor: t.line } }}>
    <Tab.Screen name="Boutique" component={ShopStack} options={{ tabBarIcon: icon('bag-handle-outline') }} />
    <Tab.Screen name="Panier" component={CartScreen} options={{ tabBarIcon: icon('cart-outline'), tabBarBadge: lines.length || undefined }} />
    <Tab.Screen name="Commandes" component={OrdersStack} options={{ tabBarIcon: icon('cube-outline') }} />
    <Tab.Screen name="Alertes" component={NotificationsScreen} options={{ tabBarIcon: icon('notifications-outline'), tabBarBadge: c.unread || undefined }} />
    <Tab.Screen name="Profil" component={ProfileScreen} options={{ tabBarIcon: icon('person-circle-outline') }} />
  </Tab.Navigator>;
}
const RAW_SCREEN: Record<Mod, React.ComponentType<any>> = { HOME: DashboardScreen, ORDERS: StaffOrdersScreen, WORKSHOP: WorkshopScreen, QUALITY: QualityScreen, STOCK: StockMovesScreen, MAINT: MaintenanceScreen, PAYMENTS: PaymentsStaffScreen, MESSAGES: MessagesScreen, ALERTS: NotificationsScreen, AGILE: AgileScreen, PLANNING: PlanningScreen, DOCS: DocumentsScreen, ADMIN: AdminScreen };
const MODULE_SCREEN = Object.fromEntries(Object.entries(RAW_SCREEN).map(([k, C]) => [k, withScreenFade(C)])) as Record<Mod, React.ComponentType<any>>;
/** Staff navigation: tabs come from the role matrix (src/roles.ts). The server still enforces every call; this only hides what the role cannot use. */
function MoreStack({ more }: { more: Mod[] }) {
  return <Stack.Navigator screenOptions={{ headerShown: false }}>
    <Stack.Screen name="MoreHome">{({ navigation }) => <MoreScreen more={more} open={k => navigation.navigate(k)} />}</Stack.Screen>
    {more.map(m => <Stack.Screen key={m} name={m} component={MODULE_SCREEN[m]} options={{ headerShown: true, title: MODULES[m].label }} />)}
    <Stack.Screen name="PROFILE" component={ProfileScreen} options={{ headerShown: true, title: 'Profil' }} />
  </Stack.Navigator>;
}
function StaffTabs() {
  const { roles } = useAuth(); const t = useTheme(); const c = useCounters(); const { tabs, more } = layoutFor(roles);
  const badge = (m: Mod) => (m === 'ALERTS' ? c.unread : m === 'MESSAGES' ? c.messages : 0) || undefined;
  return <Tab.Navigator screenOptions={{ headerShown: false, tabBarActiveTintColor: t.accent, tabBarStyle: { backgroundColor: t.surface, borderTopColor: t.line } }}>
    {tabs.map(m => <Tab.Screen key={m} name={m} component={MODULE_SCREEN[m]} options={{ title: MODULES[m].label, tabBarIcon: icon(MODULES[m].icon as any), tabBarBadge: badge(m) }} />)}
    <Tab.Screen name="MORE" options={{ title: 'Plus', tabBarIcon: icon('ellipsis-horizontal-circle-outline') }}>{() => <MoreStack more={more} />}</Tab.Screen>
  </Tab.Navigator>;
}

function AuthStack() {
  return <Stack.Navigator screenOptions={{ headerShown: false }}>
    <Stack.Screen name="Welcome">{({ navigation }) => <HomeScreen onLoginPress={() => navigation.navigate('Login')} />}</Stack.Screen>
    <Stack.Screen name="Login">{({ navigation }) => <LoginScreen onBack={() => navigation.goBack()} />}</Stack.Screen>
  </Stack.Navigator>;
}

function Root() {
  const auth = useAuth(); const t = useTheme(); const scheme = useColorScheme();
  const [splashDone, setSplashDone] = useState(false);
  const finishSplash = React.useCallback(() => setSplashDone(true), []);
  useEffect(() => { bindAuth(auth.getToken, () => { auth.getToken(); }); }, [auth.getToken]);
  // Safety net: the splash can never keep the app hostage (if its animation callback never fires).
  useEffect(() => { const id = setTimeout(() => setSplashDone(true), 8000); return () => clearTimeout(id); }, []);
  if (!splashDone) return <><SplashScreen ready={auth.ready} onFinish={finishSplash} /><StatusBar style={scheme === 'dark' ? 'light' : 'dark'} /></>;
  const base = scheme === 'dark' ? DarkTheme : DefaultTheme;
  const nav = { ...base, colors: { ...base.colors, background: t.bg, card: t.surface, text: t.ink, border: t.line, primary: t.accent } };
  return <NavigationContainer theme={nav}>{!auth.token ? <AuthStack /> : <BiometricGate><NotificationsProvider staff={auth.staff}>{auth.staff ? <StaffTabs /> : <CustomerTabs />}</NotificationsProvider></BiometricGate>}<StatusBar style={scheme === 'dark' ? 'light' : 'dark'} /></NavigationContainer>;
}
export default function App() { return <SafeAreaProvider><AuthProvider><CartProvider><Root /></CartProvider></AuthProvider></SafeAreaProvider>; }
