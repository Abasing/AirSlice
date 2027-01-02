"""Convert bare `return` statements inside handleSingleRequest to `return true`
and fix the function tail (streams are closed by the caller now)."""
import re

PATH = "/home/z/my-project/AirSlice/app/src/main/java/com/abasing/airslice/data/LocalServerEngine.kt"

with open(PATH, "r", encoding="utf-8") as f:
    lines = f.readlines()

start, end = 257, 930  # 1-indexed inclusive range of handleSingleRequest body
count = 0
for i in range(start - 1, min(end, len(lines))):
    m = re.match(r"^(\s+)return\s*$", lines[i])
    if m:
        lines[i] = f"{m.group(1)}return true\n"
        count += 1

print(f"converted {count} bare returns to `return true`")

text = "".join(lines)

# Fix the tail of handleSingleRequest: the old catch/finally closed streams;
# that duty moved to handleClientRequest. Detect the tail by its unique
# comment+pattern and replace.
old_tail = """        } catch (e: Exception) {
            if (e !is SocketException && e.message?.contains("Socket closed", ignoreCase = true) != true) {
                e.printStackTrace()
            }
        } finally {
            closeQuietly(inputStream)
            closeQuietly(outputStream)
            closeQuietly(clientSocket)

            inputStream?.let { activeConnections.remove(it) }
            outputStream?.let { activeConnections.remove(it) }
            activeConnections.remove(clientSocket)
            activeClientSockets.remove(clientSocket)
        }
    }
"""
new_tail = """            return true
        } catch (_: java.net.SocketTimeoutException) {
            // Idle keep-alive read past soTimeout — quiet close
            return false
        } catch (e: Exception) {
            if (e !is SocketException && e.message?.contains("Socket closed", ignoreCase = true) != true) {
                e.printStackTrace()
            }
            return false
        }
    }
"""
# There are two occurrences of the old tail pattern? handleClientRequest's tail
# was already rewritten in the previous edit, so exactly one should remain.
occurrences = text.count(old_tail)
print("tail occurrences:", occurrences)
if occurrences == 1:
    text = text.replace(old_tail, new_tail)
elif occurrences > 1:
    # Replace only the first (handleSingleRequest comes before any other match)
    text = text.replace(old_tail, new_tail, 1)
else:
    raise SystemExit("EXPECTED TAIL NOT FOUND — inspect manually")

with open(PATH, "w", encoding="utf-8") as f:
    f.write(text)
print("done")
