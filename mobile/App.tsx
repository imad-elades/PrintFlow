import React, { useEffect } from 'react';
import { ActivityIndicator, View, useColorScheme } from 'react-native';
import { NavigationContainer, DefaultTheme, DarkTheme } from '@react-navigation/native';
import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import { createNativeStackNavigator } from '@react-navigation/native-stack';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { StatusBar } from 'expo-status-bar';
import { Ionicons } from '@expo/vector-icons';
import { AuthProvider, useAuth } from './src/auth';
import { CartProvider, useCart } from './src/cart';
import { bindAuth } from './src/api';
import { useTheme } from './src/theme';
import { hasAny } from './src/domain';
import LoginScreen from './src/screens/LoginScreen';
import { ShopScreen, ProductScreen } from './src/screens/ShopScreen';
import CartScreen from './src/screens/CartScreen';
import { MyOrdersScreen, OrderDetailScreen, PayScreen } from './src/screens/OrdersScreen';
import { DashboardScreen, StaffOrdersScreen, PaymentsStaffScreen, WorkshopScreen } from './src/screens/StaffScreens';
import ProfileScreen from './src/screens/ProfileScreen';

const Tab = createBottomTabNavigator(); const Stack = createNativeStackNavigator();
const icon = (g: React.ComponentProps<typeof Ionicons>['name']) => ({ color, size }: { focused: boolean; color: string; size: number }) => <Ionicons name={g} size={size} color={color} />;

function ShopStack() { return <Stack.Navigator screenOptions={{ headerShown: false }}><Stack.Screen name="Shop" component={ShopScreen} /><Stack.Screen name="Product" component={ProductScreen} options={{ headerShown: true, title: 'Produit', headerBackTitle: 'Boutique' }} /></Stack.Navigator>; }
function OrdersStack() { return <Stack.Navigator screenOptions={{ headerShown: false }}><Stack.Screen name="MyOrders" component={MyOrdersScreen} /><Stack.Screen name="OrderDetail" component={OrderDetailScreen} options={{ headerShown: true, title: 'Commande' }} /><Stack.Screen name="Pay" component={PayScreen} options={{ headerShown: true, title: 'Paiement' }} /></Stack.Navigator>; }

function CustomerTabs() {
  const { lines } = useCart(); const t = useTheme();
  return <Tab.Navigator screenOptions={{ headerShown: false, tabBarActiveTintColor: t.accent, tabBarStyle: { backgroundColor: t.surface, borderTopColor: t.line } }}>
    <Tab.Screen name="Boutique" component={ShopStack} options={{ tabBarIcon: icon('bag-handle-outline') }} />
    <Tab.Screen name="Panier" component={CartScreen} options={{ tabBarIcon: icon('cart-outline'), tabBarBadge: lines.length || undefined }} />
    <Tab.Screen name="Commandes" component={OrdersStack} options={{ tabBarIcon: icon('cube-outline') }} />
    <Tab.Screen name="Profil" component={ProfileScreen} options={{ tabBarIcon: icon('person-circle-outline') }} />
  </Tab.Navigator>;
}
function StaffTabs() {
  const { roles } = useAuth(); const t = useTheme();
  return <Tab.Navigator screenOptions={{ headerShown: false, tabBarActiveTintColor: t.accent, tabBarStyle: { backgroundColor: t.surface, borderTopColor: t.line } }}>
    <Tab.Screen name="Accueil" component={DashboardScreen} options={{ tabBarIcon: icon('stats-chart-outline') }} />
    {hasAny(roles, 'ADMIN', 'MANAGER', 'SALES', 'PRODUCTION_MANAGER', 'QUALITY') && <Tab.Screen name="Commandes" component={StaffOrdersScreen} options={{ tabBarIcon: icon('cube-outline') }} />}
    <Tab.Screen name="Atelier" component={WorkshopScreen} options={{ tabBarIcon: icon('construct-outline') }} />
    {hasAny(roles, 'ADMIN', 'MANAGER', 'SALES') && <Tab.Screen name="Paiements" component={PaymentsStaffScreen} options={{ tabBarIcon: icon('card-outline') }} />}
    <Tab.Screen name="Profil" component={ProfileScreen} options={{ tabBarIcon: icon('person-circle-outline') }} />
  </Tab.Navigator>;
}

function Root() {
  const auth = useAuth(); const t = useTheme(); const scheme = useColorScheme();
  useEffect(() => { bindAuth(auth.getToken, () => { auth.getToken(); }); }, [auth.getToken]);
  if (!auth.ready) return <View style={{ flex: 1, backgroundColor: t.bg, alignItems: 'center', justifyContent: 'center' }}><ActivityIndicator color={t.accent} /></View>;
  const base = scheme === 'dark' ? DarkTheme : DefaultTheme;
  const nav = { ...base, colors: { ...base.colors, background: t.bg, card: t.surface, text: t.ink, border: t.line, primary: t.accent } };
  return <NavigationContainer theme={nav}>{!auth.token ? <LoginScreen /> : auth.staff ? <StaffTabs /> : <CustomerTabs />}<StatusBar style={scheme === 'dark' ? 'light' : 'dark'} /></NavigationContainer>;
}
export default function App() { return <SafeAreaProvider><AuthProvider><CartProvider><Root /></CartProvider></AuthProvider></SafeAreaProvider>; }
