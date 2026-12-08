import { useLocalSearchParams } from 'expo-router';
import { ScrollView, StyleSheet } from 'react-native';
import { EmptyState } from '../../components/feedback';
import { colors, layout } from '../../theme';

export default function StationDetailRoute() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <EmptyState
        title={`Station ${id ?? ''}`}
        description="Connector availability provenance and charging session launcher."
      />
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background.background },
  content: { padding: layout.screenHorizontalPadding },
});
