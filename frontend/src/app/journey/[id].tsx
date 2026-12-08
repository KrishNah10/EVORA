import { useLocalSearchParams } from 'expo-router';
import { ScrollView, StyleSheet } from 'react-native';
import { EmptyState } from '../../components/feedback';
import { colors, layout } from '../../theme';

export default function JourneyDetailRoute() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <EmptyState
        title={`Journey ${id ?? ''}`}
        description="Offline journey details and waypoint management."
      />
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background.background },
  content: { padding: layout.screenHorizontalPadding },
});
