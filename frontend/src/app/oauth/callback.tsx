import { useEffect } from 'react';
import { useRouter } from 'expo-router';
import { View, StyleSheet } from 'react-native';
import { LoadingState } from '../../components/feedback';
import { colors, layout } from '../../theme';

/**
 * Handles the approved OAuth redirect URI `evora://oauth/callback` inside Expo Router
 * so system browser redirects back from Keycloak never trigger an "Unmatched Route" screen.
 */
export default function OAuthCallbackRoute() {
  const router = useRouter();

  useEffect(() => {
    const timer = setTimeout(() => {
      router.replace('/(tabs)/settings');
    }, 50);
    return () => clearTimeout(timer);
  }, [router]);

  return (
    <View style={styles.screen}>
      <LoadingState message="Completing EVORA authentication..." />
    </View>
  );
}

const styles = StyleSheet.create({
  screen: {
    flex: 1,
    backgroundColor: colors.background.background,
    justifyContent: 'center',
    padding: layout.screenHorizontalPadding,
  },
});
