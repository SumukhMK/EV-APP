import { Blob } from 'expo-blob';

// expo/fetch constructs response blobs using the global constructor. React
// Native's legacy Blob lacks text()/arrayBuffer(), which PDF validation needs.
Object.defineProperty(globalThis, 'Blob', { value: Blob, writable: true, configurable: true });
