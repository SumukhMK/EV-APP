import { useRef, useState } from 'react';
import { ActivityIndicator, Modal, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { WebView } from 'react-native-webview';
import { Asset } from 'expo-asset';
import { File } from 'expo-file-system';
import { useQuery } from '@tanstack/react-query';
import { spacing as s } from '@fleetech/shared/design/metrics';
import { Button, Label } from '../components/ui';
import { useAppTheme } from '../theme';
import { getReceiptFile } from './receipts';
import { receiptOperation } from './receiptErrors';

export function ReceiptPreviewModal({ paymentId, receiptNumber, onClose, onDownload }: {
  paymentId: string; receiptNumber: string; onClose(): void; onDownload(): void;
}) {
  const { colors } = useAppTheme();
  const web = useRef<WebView<object>>(null);
  const [rendered, setRendered] = useState(false);
  const [failed, setFailed] = useState<string | null>(null);
  const document = useQuery({ queryKey: ['receipt-preview', paymentId], retry: false,
    queryFn: async () => {
      const file = await getReceiptFile(paymentId);
      return receiptOperation('preview', async () => {
        // Bundled locally: no receipt data is uploaded to a viewer service.
        const asset = await Asset.fromModule(require('../../.generated/receipt-viewer.html')).downloadAsync();
        if (!asset.localUri) throw new Error('Receipt renderer unavailable');
        return { html: await new File(asset.localUri).text(), base64: await file.base64() };
      });
    } });
  const error = failed || document.isError;
  return <Modal visible animationType="slide" onRequestClose={onClose}>
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.base.bg }}>
      <View style={{ padding: s.lg, gap: s.md }}>
        <Label accessibilityRole="header">{receiptNumber}</Label>
        <View style={{ flexDirection: 'row', gap: s.md }}>
          <Button style={{ flex: 1 }} onPress={onClose}>Close preview</Button>
          <Button style={{ flex: 1 }} icon="download-outline" onPress={onDownload}>Download</Button>
        </View>
      </View>
      {error ? <View style={{ padding: s.lg, gap: s.md }}>
        <Label accessibilityRole="alert">Could not preview this receipt. Close the preview and try again, or select Download.</Label>
      </View> : <>
        {!rendered && <View style={{ padding: s.md, gap: s.sm }}>
          <ActivityIndicator color={colors.base.accent} /><Label>Loading receipt…</Label>
        </View>}
        {document.data && <WebView<object> ref={web} style={{ flex: 1, backgroundColor: colors.base.surface }}
          accessibilityLabel={`Receipt preview ${receiptNumber}`}
          source={{ html: document.data.html }} originWhitelist={['*']}
          onShouldStartLoadWithRequest={request => request.url === 'about:blank'}
          allowFileAccess={false} allowFileAccessFromFileURLs={false} allowUniversalAccessFromFileURLs={false}
          sharedCookiesEnabled={false} thirdPartyCookiesEnabled={false} javaScriptCanOpenWindowsAutomatically={false}
          setSupportMultipleWindows={false} onError={event => setFailed(`load:${event.nativeEvent.code}:${event.nativeEvent.description}`)} onContentProcessDidTerminate={() => setFailed('renderer')}
          onRenderProcessGone={() => setFailed('terminated')}
          onMessage={event => {
            let message: unknown;
            try { message = JSON.parse(event.nativeEvent.data); } catch { setFailed('renderer'); return; }
            if (!message || typeof message !== 'object' || !('type' in message)) return;
            if (message.type === 'ready') web.current?.postMessage(JSON.stringify({ type: 'receipt', base64: document.data.base64 }));
            if (message.type === 'rendered') setRendered(true);
            if (message.type === 'error') setFailed('renderer');
          }} />}
      </>}
    </SafeAreaView>
  </Modal>;
}
