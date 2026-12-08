import { useRouter } from 'expo-router';
import { View, StyleSheet } from 'react-native';
import { EmptyState } from '../components/feedback';
import { colors, layout } from '../theme';

export default function NotFoundRoute() {
  const router = useRouter();
  return (
    <View style={styles.screen}>
      <EmptyState
        title="Screen Not Found"
        description="Return cleanly to EVORA Home."
        actionLabel="Go to Home"
        onAction={() => router.replace('/(tabs)')}
      />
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
