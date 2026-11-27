import psycopg2

try:
    conn = psycopg2.connect(dbname='grocery_store', user='postgres', password='5780', host='localhost', port=5432)
    cur = conn.cursor()
    cur.execute("SELECT name, default_version FROM pg_available_extensions WHERE name = 'vector';")
    row = cur.fetchone()
    print("pgvector available:", row)
    conn.close()
except Exception as e:
    print("Error:", e)
