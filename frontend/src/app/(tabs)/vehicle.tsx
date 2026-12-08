import { ScrollView, StyleSheet } from 'react-native';
import { EmptyState } from '../../components/feedback';
import { colors, layout, spacing } from '../../theme';

export default function VehicleTab() {
  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <EmptyState
        title="Vehicles"
        description="Verified EV battery specs and saved user vehicles."
      />
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background.background },
  content: { padding: layout.screenHorizontalPadding, gap: spacing.md },
});
