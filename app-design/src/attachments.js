function attachmentRequest(mode, operation) {
  return new Promise((resolve, reject) => {
    const open = indexedDB.open('mes-design-documents', 1);
    open.onupgradeneeded = () => open.result.createObjectStore('documents');
    open.onerror = () => reject(open.error);
    open.onsuccess = () => {
      const database = open.result;
      const transaction = database.transaction('documents', mode);
      const request = operation(transaction.objectStore('documents'));
      transaction.oncomplete = () => { database.close(); resolve(request.result); };
      transaction.onabort = () => { database.close(); reject(transaction.error); };
    };
  });
}

export const saveAttachment = (id, file) => attachmentRequest('readwrite', store => store.put(file, id));
export const removeAttachment = id => attachmentRequest('readwrite', store => store.delete(id));

export async function downloadAttachment(id, filename) {
  const file = await attachmentRequest('readonly', store => store.get(id));
  if (!file) return false;
  const url = URL.createObjectURL(file);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
  return true;
}
