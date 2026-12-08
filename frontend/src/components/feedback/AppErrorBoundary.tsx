import { Component, type ErrorInfo, type ReactNode } from 'react';
import { StyleSheet, View } from 'react-native';
import { colors, layout, spacing } from '../../theme';
import { AppBadge } from '../ui/AppBadge';
import { AppButton } from '../ui/AppButton';
import { AppCard } from '../ui/AppCard';
import { AppText } from '../ui/AppText';

interface Props {
  children: ReactNode;
  onReset?: () => void;
  title?: string;
}

interface State {
  hasError: boolean;
  message: string;
}

export class AppErrorBoundary extends Component<Props, State> {
  state: State = { hasError: false, message: '' };

  static getDerivedStateFromError(error: Error): State {
    return {
      hasError: true,
      message: error.message || 'An unexpected UI error occurred.',
    };
  }

  componentDidCatch(error: Error, info: ErrorInfo): void {
    console.error('[AppErrorBoundary]', error.message, info.componentStack);
  }

  private handleReset = () => {
    this.setState({ hasError: false, message: '' });
    this.props.onReset?.();
  };

  render(): ReactNode {
    if (!this.state.hasError) {
      return this.props.children;
    }

    return (
      <View style={styles.container}>
        <AppCard elevated padding="lg" style={styles.card}>
          <AppBadge label="Screen Recovery" tone="error" />
          <AppText variant="h2">{this.props.title ?? 'Something went wrong'}</AppText>
          <AppText variant="bodySmall" color={colors.text.secondary}>
            {this.state.message} Your offline SQLite data has not been touched.
          </AppText>
          <AppButton label="Reload Screen" onPress={this.handleReset} fullWidth />
        </AppCard>
      </View>
    );
  }
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: colors.background.background,
    justifyContent: 'center',
    padding: layout.screenHorizontalPadding,
  },
  card: {
    gap: spacing.md,
  },
});
